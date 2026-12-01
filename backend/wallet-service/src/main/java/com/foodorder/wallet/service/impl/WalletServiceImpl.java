package com.foodorder.wallet.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.foodorder.common.exception.BusinessException;
import com.foodorder.common.web.PageSupport;
import com.foodorder.wallet.dto.WalletPayDTO;
import com.foodorder.wallet.dto.WalletRechargeDTO;
import com.foodorder.wallet.dto.WalletRefundDTO;
import com.foodorder.wallet.dto.WalletTransactionQueryDTO;
import com.foodorder.wallet.entity.WalletAccount;
import com.foodorder.wallet.entity.WalletTransaction;
import com.foodorder.wallet.mapper.WalletAccountMapper;
import com.foodorder.wallet.mapper.WalletTransactionMapper;
import com.foodorder.wallet.service.WalletService;
import com.foodorder.wallet.vo.WalletAccountVO;
import com.foodorder.wallet.vo.WalletTransactionVO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.ThreadLocalRandom;

@Service
@Slf4j
public class WalletServiceImpl implements WalletService {
    // 资金变动的审计日志：流水表记的是"结果"，这里记的是"经过"——被拒的请求不落流水，
    // 没有日志就是零痕迹（本次审查的可观测性严重项）。金额/单号非 PII，可入日志。

    private static final String TYPE_RECHARGE = "RECHARGE";
    private static final String TYPE_PAY = "PAY";
    private static final String TYPE_REFUND = "REFUND";
    private static final String BIZ_RECHARGE = "RECHARGE";
    private static final int MONEY_SCALE = 2;
    /**
     * 客户端充值请求号的命名空间前缀，与 payment-service 的内部键
     * （{@code WALLET_PAY_ORDER_*} / {@code WALLET_REVERSAL_ORDER_*} / {@code WALLET_REFUND_ORDER_*}）
     * 天然不相交，详见 {@link #scopedRechargeRequestNo}。
     */
    private static final String CLIENT_RECHARGE_REQUEST_NO_PREFIX = "USER_RECHARGE_";
    /**
     * 客户端请求号长度上限。库中 {@code request_no} 为 VARCHAR(128)，
     * 前缀（14）+ 最长 userId（19）+ 分隔符（1）= 34，取 64 留足余量。
     */
    private static final int MAX_CLIENT_REQUEST_NO_LENGTH = 64;
    private static final DateTimeFormatter NO_TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    private final WalletAccountMapper accountMapper;
    private final WalletTransactionMapper transactionMapper;
    private final boolean sandboxRechargeEnabled;
    private final WalletRefundOriginCoordinator refundOrigin;

    WalletServiceImpl(WalletAccountMapper accountMapper, WalletTransactionMapper transactionMapper) {
        this(accountMapper, transactionMapper, false);
    }

    public WalletServiceImpl(
            WalletAccountMapper accountMapper,
            WalletTransactionMapper transactionMapper,
            @Value("${foodorder.wallet.sandbox-recharge-enabled:false}") boolean sandboxRechargeEnabled
    ) {
        this(accountMapper, transactionMapper, sandboxRechargeEnabled, null);
    }

    @Autowired
    public WalletServiceImpl(WalletAccountMapper accountMapper, WalletTransactionMapper transactionMapper,
            @Value("${foodorder.wallet.sandbox-recharge-enabled:false}") boolean sandboxRechargeEnabled,
            WalletRefundOriginCoordinator refundOrigin) {
        this.accountMapper = accountMapper;
        this.transactionMapper = transactionMapper;
        this.sandboxRechargeEnabled = sandboxRechargeEnabled;
        this.refundOrigin = refundOrigin;
    }

    @Override
    public WalletAccountVO getAccount(Long userId) {
        return toAccountVO(requireAccount(userId));
    }

    @Override
    public Page<WalletTransactionVO> pageTransactions(Long userId, WalletTransactionQueryDTO dto) {
        WalletTransactionQueryDTO query = dto == null ? new WalletTransactionQueryDTO() : dto;
        Page<WalletTransaction> page = new Page<>(PageSupport.current(query.getCurrent()), PageSupport.size(query.getSize()));
        LambdaQueryWrapper<WalletTransaction> wrapper = new LambdaQueryWrapper<WalletTransaction>()
                .eq(WalletTransaction::getUserId, userId);
        if (StringUtils.hasText(query.getType())) {
            wrapper.eq(WalletTransaction::getType, query.getType().trim().toUpperCase());
        }
        wrapper.orderByDesc(WalletTransaction::getCreateTime);
        transactionMapper.selectPage(page, wrapper);

        Page<WalletTransactionVO> voPage = new Page<>(page.getCurrent(), page.getSize(), page.getTotal());
        voPage.setRecords(page.getRecords().stream().map(this::toTransactionVO).toList());
        return voPage;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public WalletTransactionVO recharge(Long userId, WalletRechargeDTO dto) {
        if (!sandboxRechargeEnabled) {
            throw new BusinessException("钱包充值通道未启用");
        }
        BigDecimal amount = normalizeAmount(dto == null ? null : dto.getAmount(), "充值金额必须大于0");
        String requestNo = scopedRechargeRequestNo(userId, dto == null ? null : dto.getRequestNo());
        WalletTransaction existing = findByRequestNo(requestNo);
        if (existing != null) {
            // 与 pay/refund 对齐：回放必须同时校验 type + amount + bizNo，只校验 user 会让
            // 同一把钥匙回放出「金额不同却返回旧流水」的假收据，调用方据此以为新金额已入账。
            ensureSameWalletRequest(existing, userId, TYPE_RECHARGE, amount, requestNo);
            log.info("充值幂等回放命中: userId={}, requestNo={}, amount={}", userId, requestNo, amount);
            return toTransactionVO(existing);
        }

        WalletAccount account = requireAccountForUpdate(userId);
        BigDecimal balanceBefore = safe(account.getBalance());
        if (accountMapper.increaseRecharge(userId, amount) <= 0) {
            throw new BusinessException("充值失败");
        }
        BigDecimal balanceAfter = balanceBefore.add(amount);
        WalletTransaction transaction = buildTransaction(
                userId,
                TYPE_RECHARGE,
                amount,
                balanceBefore,
                balanceAfter,
                BIZ_RECHARGE,
                requestNo,
                requestNo,
                dto == null ? null : dto.getRemark()
        );
        insertLedgerOrRollback(transaction, "充值请求已处理");
        log.info("充值入账: userId={}, amount={}, balanceAfter={}, requestNo={}", userId, amount, balanceAfter, requestNo);
        return toTransactionVO(transaction);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public WalletTransactionVO pay(WalletPayDTO dto) {
        Long userId = requireUserId(dto == null ? null : dto.getUserId());
        BigDecimal amount = normalizeAmount(dto.getAmount(), "支付金额必须大于0");
        String requestNo = requireRequestNo(dto.getRequestNo());
        WalletTransaction existing = findByRequestNo(requestNo);
        if (existing != null) {
            ensureSameWalletRequest(existing, userId, TYPE_PAY, amount, dto.getBizNo());
            log.info("支付幂等回放命中: userId={}, requestNo={}, amount={}, bizNo={}", userId, requestNo, amount, dto.getBizNo());
            return toTransactionVO(existing);
        }

        WalletAccount account = requireAccountForUpdate(userId);
        BigDecimal balanceBefore = safe(account.getBalance());
        if (accountMapper.decreaseForPayment(userId, amount) <= 0) {
            log.warn("支付余额不足: userId={}, amount={}, requestNo={}, bizNo={}", userId, amount, requestNo, dto.getBizNo());
            throw new BusinessException("余额不足");
        }
        BigDecimal balanceAfter = balanceBefore.subtract(amount);
        WalletTransaction transaction = buildTransaction(
                userId,
                TYPE_PAY,
                amount,
                balanceBefore,
                balanceAfter,
                normalizeText(dto.getBizType(), "PAYMENT"),
                dto.getBizNo(),
                requestNo,
                dto.getRemark()
        );
        insertLedgerOrRollback(transaction, "支付请求已处理");
        log.info("支付扣款: userId={}, amount={}, balanceAfter={}, requestNo={}, bizNo={}", userId, amount, balanceAfter, requestNo, dto.getBizNo());
        return toTransactionVO(transaction);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public WalletTransactionVO refund(WalletRefundDTO dto) {
        Long userId = requireUserId(dto == null ? null : dto.getUserId());
        BigDecimal amount = normalizeAmount(dto.getAmount(), "退款金额必须大于0");
        String requestNo = requireRequestNo(dto.getRequestNo());
        boolean usesOrigin = refundOrigin != null && refundOrigin.usesOrigin(dto);
        if (dto.getProtocolVersion() != null && !usesOrigin) {
            throw new BusinessException("钱包原扣款退款协议未启用");
        }
        WalletTransaction existing = findByRequestNo(requestNo);
        if (existing != null) {
            ensureSameWalletRequest(existing, userId, TYPE_REFUND, amount, dto.getBizNo());
            if (usesOrigin) refundOrigin.validateReplay(dto, existing);
            log.info("退款幂等回放命中: userId={}, requestNo={}, amount={}, bizNo={}", userId, requestNo, amount, dto.getBizNo());
            return toTransactionVO(existing);
        }

        WalletAccount account = requireAccountForUpdate(userId);
        BigDecimal balanceBefore = safe(account.getBalance());
        WalletTransaction original = null;
        if (usesOrigin) original = refundOrigin.requireCapacity(dto, amount);
        else requireRefundWithinPaid(userId, dto.getBizNo(), amount);
        if (accountMapper.increaseRefund(userId, amount) <= 0) {
            throw new BusinessException("退款入账失败");
        }
        BigDecimal balanceAfter = balanceBefore.add(amount);
        WalletTransaction transaction = buildTransaction(
                userId,
                TYPE_REFUND,
                amount,
                balanceBefore,
                balanceAfter,
                normalizeText(dto.getBizType(), "PAYMENT_REFUND"),
                dto.getBizNo(),
                requestNo,
                dto.getRemark()
        );
        insertLedgerOrRollback(transaction, "退款请求已处理");
        if (usesOrigin) refundOrigin.bind(transaction, original);
        log.info("退款入账: userId={}, amount={}, balanceAfter={}, requestNo={}, bizNo={}", userId, amount, balanceAfter, requestNo, dto.getBizNo());
        return toTransactionVO(transaction);
    }

    /**
     * 写入流水，撞 uk_wallet_request_no 时转业务异常触发回滚。
     *
     * <p>【不能】收敛为「返回对手那一行」当作幂等成功：走到这里时余额【已经动过】
     * （increaseRecharge / decreaseForPayment / increaseRefund 都在 insert 之前），
     * 吞掉冲突会提交成「余额动了两次、流水只有一条」的账实不符。
     * 抛异常让 {@code @Transactional} 把这次金额变动一并回滚，才是唯一正确的处置。
     *
     * <p>各方法开头的 findByRequestNo 预检在并发下会同时通过（TOCTOU）——
     * payment-service 重试、MQ 重投都会产生同 requestNo 的并发请求，唯一键才是最终防线。
     * 原先未捕获时资金语义其实是对的（照样回滚），缺陷仅是以 500 暴露给调用方；
     * 转业务异常后调用方能识别为「已处理」而不是当成系统故障继续重试。
     *
     * <p>更彻底的改法是像 product-service 的 deductStock 那样【流水先行】
     * （先插幂等行再动余额），那时收敛为幂等成功才合法；此处保持窄修复。
     */
    private void insertLedgerOrRollback(WalletTransaction transaction, String duplicateMessage) {
        try {
            transactionMapper.insert(transaction);
        } catch (DuplicateKeyException ex) {
            throw new BusinessException(duplicateMessage);
        }
    }

    @Override
    public WalletTransactionVO findTransactionByRequestNo(String requestNo) {
        if (!StringUtils.hasText(requestNo)) {
            return null;
        }
        WalletTransaction transaction = findByRequestNo(requestNo.trim());
        return transaction == null ? null : toTransactionVO(transaction);
    }

    private WalletAccount requireAccount(Long userId) {
        WalletAccount account = accountMapper.selectOne(new LambdaQueryWrapper<WalletAccount>()
                .eq(WalletAccount::getUserId, userId));
        if (account != null) {
            return account;
        }
        LocalDateTime now = LocalDateTime.now();
        account = new WalletAccount();
        account.setUserId(userId);
        account.setBalance(BigDecimal.ZERO);
        account.setTotalRecharged(BigDecimal.ZERO);
        account.setTotalPaid(BigDecimal.ZERO);
        account.setTotalRefunded(BigDecimal.ZERO);
        account.setCreateTime(now);
        account.setUpdateTime(now);
        try {
            accountMapper.insert(account);
        } catch (DuplicateKeyException ex) {
            // 并发首次建户：两个请求都读到"账户不存在"，uk_wallet_account_user 挡下后者。
            // 建账户本身无副作用（各项金额恒为 0），收敛到对手刚建的那一行即可；
            // 调用方要的只是"拿到一个可用账户"，随后的加减金额都走原子条件 UPDATE。
            WalletAccount concurrent = accountMapper.selectByUserIdForUpdate(userId);
            if (concurrent == null) {
                throw ex;
            }
            return concurrent;
        }
        return account;
    }

    private WalletTransaction findByRequestNo(String requestNo) {
        return transactionMapper.selectOne(new LambdaQueryWrapper<WalletTransaction>()
                .eq(WalletTransaction::getRequestNo, requestNo));
    }

    /**
     * Lock the account row before changing money so before/after snapshots belong
     * to the same serialized balance transition.
     */
    private WalletAccount requireAccountForUpdate(Long userId) {
        WalletAccount account = accountMapper.selectByUserIdForUpdate(userId);
        if (account != null) {
            return account;
        }
        requireAccount(userId);
        account = accountMapper.selectByUserIdForUpdate(userId);
        if (account == null) {
            throw new BusinessException("钱包账户不存在");
        }
        return account;
    }

    private WalletTransaction buildTransaction(
            Long userId,
            String type,
            BigDecimal amount,
            BigDecimal balanceBefore,
            BigDecimal balanceAfter,
            String bizType,
            String bizNo,
            String requestNo,
            String remark
    ) {
        WalletTransaction transaction = new WalletTransaction();
        transaction.setUserId(userId);
        transaction.setTransactionNo(generateNo());
        transaction.setType(type);
        transaction.setAmount(amount);
        transaction.setBalanceBefore(balanceBefore);
        transaction.setBalanceAfter(balanceAfter);
        transaction.setBizType(bizType);
        transaction.setBizNo(bizNo);
        transaction.setRequestNo(requestNo);
        transaction.setRemark(remark);
        transaction.setCreateTime(LocalDateTime.now());
        return transaction;
    }

    private void ensureSameUser(WalletTransaction existing, Long userId) {
        if (!existing.getUserId().equals(userId)) {
            throw new BusinessException("钱包请求号已被其他用户使用");
        }
    }

    private void ensureSameWalletRequest(WalletTransaction existing, Long userId, String type, BigDecimal amount, String bizNo) {
        ensureSameUser(existing, userId);
        if (!type.equals(existing.getType())
                || existing.getAmount().compareTo(amount) != 0
                || !normalizeText(existing.getBizNo(), "").equals(normalizeText(bizNo, ""))) {
            throw new BusinessException("钱包请求与原交易不一致");
        }
    }

    /**
     * 钱包侧的超额退款最后防线：同一 bizNo 上「已退金额 + 本次退款」不得超过该笔业务的实付金额。
     *
     * <p>此前钱包完全信任调用方的 requestNo 纪律——支付服务用 {@code WALLET_REFUND_ORDER_x} /
     * {@code WALLET_REVERSAL_ORDER_x_ATTEMPT_n} 保证同一动作不重复。但这只挡得住「同一请求重放」，
     * 挡不住「不同请求各退一次」：冲正与退款是两把不同的钥匙，若一笔订单先被冲正又走了退款流程，
     * 或调用方拼错幂等键，钱就凭空多出来了。资金出账口必须自己守住上限，不能外包给调用方。
     *
     * <p>两个汇总都必须是锁定读（FOR UPDATE）：锁 PAY 行让同一 bizNo 的并发退款串行化
     * （REFUND 行可能尚不存在，PAY 行才是必然存在的锚点）；REFUND 汇总若用普通 SELECT，
     * REPEATABLE READ 下读到的是取锁前的事务快照，看不到并发方刚提交的退款行，
     * 串行化就名存实亡——详见 WalletTransactionMapper.sumRefundedForUpdate 的注释。
     */
    private void requireRefundWithinPaid(Long userId, String bizNo, BigDecimal amount) {
        String scopedBizNo = normalizeText(bizNo, "");
        if (scopedBizNo.isEmpty()) {
            throw new BusinessException("业务单号不能为空");
        }
        BigDecimal paid = safe(transactionMapper.sumPaidForUpdate(userId, scopedBizNo));
        BigDecimal refunded = safe(transactionMapper.sumRefundedForUpdate(userId, scopedBizNo));
        if (refunded.add(amount).compareTo(paid) > 0) {
            // 该拒绝是资金防线的触发点：可能是调用方拼错幂等键，也可能是并发/攻击尝试，必须留痕。
            log.warn("退款超出实付上限被拒: userId={}, bizNo={}, amount={}, 已退={}, 实付={}",
                    userId, scopedBizNo, amount, refunded, paid);
            throw new BusinessException("退款金额超过该笔业务的实付金额");
        }
    }

    private BigDecimal normalizeAmount(BigDecimal amount, String message) {
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BusinessException(message);
        }
        try {
            return amount.setScale(MONEY_SCALE, RoundingMode.UNNECESSARY);
        } catch (ArithmeticException ex) {
            throw new BusinessException("金额最多保留2位小数");
        }
    }

    private Long requireUserId(Long userId) {
        if (userId == null) {
            throw new BusinessException("用户ID不能为空");
        }
        return userId;
    }

    private String requireRequestNo(String requestNo) {
        if (!StringUtils.hasText(requestNo)) {
            throw new BusinessException("请求号不能为空");
        }
        return requestNo.trim();
    }

    /**
     * 把客户端提交的充值请求号收进「按用户隔离」的命名空间，作为真正写库的幂等键。
     *
     * <p>【为什么不能直接用客户端给的值】{@code uk_wallet_request_no} 是**全表全类型共享**的唯一键，
     * 而 recharge 的 requestNo 来自请求体、完全由用户控制（`/api/wallet/recharge`）。直接落库意味着
     * 用户可以往内部幂等键的命名空间里塞行：
     * <ul>
     *   <li>用 {@code WALLET_PAY_ORDER_{orderId}_ATTEMPT_1} 充值 0.01 元占位。该键正是
     *       payment-service 扣款用的键（{@code PaymentServiceImpl.walletDebitRequestNo}）。</li>
     *   <li>随后下单不付。{@code PaymentTimeoutTask} 关单前会用同一把键回查
     *       「钱是否真扣了」（{@code findWalletDebit} → {@code findTransactionByRequestNo}），
     *       命中这条 RECHARGE 行后走 {@code settleAlreadyDebitedPayment}，把支付单推进 PAID
     *       并通知订单已支付 —— 用户 0.01 元换到整单，且余额是**加**而非扣。</li>
     * </ul>
     * 该回查链路目前无法自我保护：{@code WalletTransactionDTO} 根本没有 type 字段，
     * payment-service 拿不到类型、无从判别命中的是贷记还是借记。因此必须在写入口就阻断。
     *
     * <p>选「按用户加前缀」而非「黑名单拒绝 {@code WALLET_} 开头」：前缀让冲突在结构上不可能发生，
     * 不依赖谁记得维护保留字列表；顺带把键按用户隔离，用户之间也无法互相占位
     * （否则 orderId 可枚举，攻击者能批量占坑阻断他人退款）。
     *
     * <p>【行为变更】写库的 request_no 形如 {@code USER_RECHARGE_{userId}_{客户端请求号}}，
     * 与改动前的裸值不同。该通道由 {@code WALLET_SANDBOX_RECHARGE_ENABLED} 控制且默认关闭，
     * 故不为历史裸值做兼容回查——若某环境曾开启并留有存量行，同一请求号重放会被视为新请求再充一次。
     */
    private String scopedRechargeRequestNo(Long userId, String clientRequestNo) {
        String trimmed = requireRequestNo(clientRequestNo);
        if (trimmed.length() > MAX_CLIENT_REQUEST_NO_LENGTH) {
            throw new BusinessException("请求号长度不能超过" + MAX_CLIENT_REQUEST_NO_LENGTH + "个字符");
        }
        return CLIENT_RECHARGE_REQUEST_NO_PREFIX + userId + "_" + trimmed;
    }

    private String normalizeText(String value, String fallback) {
        return StringUtils.hasText(value) ? value.trim() : fallback;
    }

    private BigDecimal safe(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }

    private String generateNo() {
        return "WT" + LocalDateTime.now().format(NO_TIME_FORMATTER)
                + String.format("%06d", ThreadLocalRandom.current().nextInt(1_000_000));
    }

    private WalletAccountVO toAccountVO(WalletAccount account) {
        WalletAccountVO vo = new WalletAccountVO();
        vo.setUserId(account.getUserId());
        vo.setBalance(safe(account.getBalance()));
        vo.setTotalRecharged(safe(account.getTotalRecharged()));
        vo.setTotalPaid(safe(account.getTotalPaid()));
        vo.setTotalRefunded(safe(account.getTotalRefunded()));
        vo.setCreateTime(account.getCreateTime());
        vo.setUpdateTime(account.getUpdateTime());
        return vo;
    }

    private WalletTransactionVO toTransactionVO(WalletTransaction transaction) {
        WalletTransactionVO vo = new WalletTransactionVO();
        vo.setId(transaction.getId());
        vo.setUserId(transaction.getUserId());
        vo.setTransactionNo(transaction.getTransactionNo());
        vo.setType(transaction.getType());
        vo.setAmount(safe(transaction.getAmount()));
        vo.setBalanceBefore(transaction.getBalanceBefore() == null ? null : transaction.getBalanceBefore().setScale(MONEY_SCALE));
        vo.setBalanceAfter(safe(transaction.getBalanceAfter()));
        vo.setBizType(transaction.getBizType());
        vo.setBizNo(transaction.getBizNo());
        vo.setRequestNo(transaction.getRequestNo());
        vo.setRemark(transaction.getRemark());
        vo.setCreateTime(transaction.getCreateTime());
        return vo;
    }
}
