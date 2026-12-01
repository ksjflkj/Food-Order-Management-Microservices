package com.foodorder.merchant.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.foodorder.common.exception.BusinessException;
import com.foodorder.common.web.PageSupport;
import com.foodorder.merchant.client.dto.NotificationCreateDTO;
import com.foodorder.merchant.dto.MerchantSettlementQueryDTO;
import com.foodorder.merchant.dto.MerchantWithdrawApplyDTO;
import com.foodorder.merchant.dto.MerchantWithdrawQueryDTO;
import com.foodorder.merchant.dto.MerchantWithdrawReviewDTO;
import com.foodorder.merchant.vo.MerchantWithdrawReviewResult;
import com.foodorder.merchant.dto.SettlementOrderDTO;
import com.foodorder.merchant.entity.Merchant;
import com.foodorder.merchant.entity.MerchantAccount;
import com.foodorder.merchant.entity.MerchantSettlementRecord;
import com.foodorder.merchant.entity.MerchantWithdraw;
import com.foodorder.merchant.mapper.MerchantAccountMapper;
import com.foodorder.merchant.mapper.MerchantMapper;
import com.foodorder.merchant.mapper.MerchantSettlementRecordMapper;
import com.foodorder.merchant.mapper.MerchantWithdrawMapper;
import com.foodorder.merchant.mapper.projection.AdminSettlementSummaryAggregate;
import com.foodorder.merchant.service.MerchantSettlementService;
import com.foodorder.merchant.vo.AdminSettlementSummaryVO;
import com.foodorder.merchant.vo.MerchantAccountVO;
import com.foodorder.merchant.vo.MerchantSettlementRecordVO;
import com.foodorder.merchant.vo.MerchantWithdrawVO;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Objects;

@Service
public class MerchantSettlementServiceImpl implements MerchantSettlementService {

    private static final String TYPE_ORDER_SETTLE = "ORDER_SETTLE";
    private static final String TYPE_ORDER_REFUND = "ORDER_REFUND";
    private static final String TYPE_WITHDRAW_APPLY = "WITHDRAW_APPLY";
    private static final String TYPE_WITHDRAW_SUCCESS = "WITHDRAW_SUCCESS";
    private static final String TYPE_WITHDRAW_REJECT = "WITHDRAW_REJECT";
    private static final String BIZ_TYPE_ORDER = "ORDER";
    private static final String BIZ_TYPE_WITHDRAW = "WITHDRAW";
    private static final String STATUS_PENDING = "PENDING";
    private static final String STATUS_APPROVED = "APPROVED";
    private static final String STATUS_REJECTED = "REJECTED";

    private final MerchantMapper merchantMapper;
    private final MerchantAccountMapper merchantAccountMapper;
    private final MerchantSettlementRecordMapper settlementRecordMapper;
    private final MerchantWithdrawMapper merchantWithdrawMapper;
    private final MerchantNotificationPublisher notificationPublisher;
    private final MerchantAfterSaleFundsService afterSaleFunds;
    private final MerchantWithdrawalQueryService withdrawalQueries;
    private final MerchantWithdrawalCoordinator withdrawalV2;

    public MerchantSettlementServiceImpl(
            MerchantMapper merchantMapper,
            MerchantAccountMapper merchantAccountMapper,
            MerchantSettlementRecordMapper settlementRecordMapper,
            MerchantWithdrawMapper merchantWithdrawMapper,
            MerchantNotificationPublisher notificationPublisher
    ) {
        this(merchantMapper, merchantAccountMapper, settlementRecordMapper, merchantWithdrawMapper,
                notificationPublisher, null);
    }

    /** 保留无提现 V2 的构造器给既有测试：提现走 V1，不带提现概览。 */
    public MerchantSettlementServiceImpl(
            MerchantMapper merchantMapper,
            MerchantAccountMapper merchantAccountMapper,
            MerchantSettlementRecordMapper settlementRecordMapper,
            MerchantWithdrawMapper merchantWithdrawMapper,
            MerchantNotificationPublisher notificationPublisher,
            MerchantAfterSaleFundsService afterSaleFunds
    ) {
        this(merchantMapper, merchantAccountMapper, settlementRecordMapper, merchantWithdrawMapper,
                notificationPublisher, afterSaleFunds, null, null);
    }

    @Autowired
    public MerchantSettlementServiceImpl(
            MerchantMapper merchantMapper,
            MerchantAccountMapper merchantAccountMapper,
            MerchantSettlementRecordMapper settlementRecordMapper,
            MerchantWithdrawMapper merchantWithdrawMapper,
            MerchantNotificationPublisher notificationPublisher,
            MerchantAfterSaleFundsService afterSaleFunds,
            MerchantWithdrawalQueryService withdrawalQueries,
            MerchantWithdrawalCoordinator withdrawalV2
    ) {
        this.merchantMapper = merchantMapper;
        this.merchantAccountMapper = merchantAccountMapper;
        this.settlementRecordMapper = settlementRecordMapper;
        this.merchantWithdrawMapper = merchantWithdrawMapper;
        this.notificationPublisher = notificationPublisher;
        this.afterSaleFunds = afterSaleFunds;
        this.withdrawalQueries = withdrawalQueries;
        this.withdrawalV2 = withdrawalV2;
    }

    @Override
    @Transactional(readOnly=true,isolation=Isolation.REPEATABLE_READ)
    public MerchantAccountVO getAccount(Long userId, Long merchantId) {
        requireMerchantOwner(userId, merchantId);
        MerchantAccount account = merchantAccountMapper.selectById(merchantId);
        MerchantAccountVO view = toAccountVO(account == null ? zeroAccount(merchantId) : account);
        if (afterSaleFunds!=null) view=afterSaleFunds.enrich(view);
        if (withdrawalQueries!=null && withdrawalQueries.ready()) view.setWithdrawalOverview(withdrawalQueries.overview(merchantId));
        return view;
    }

    @Override
    public Page<MerchantSettlementRecordVO> pageRecords(Long userId, MerchantSettlementQueryDTO query) {
        MerchantSettlementQueryDTO safeQuery = query == null ? new MerchantSettlementQueryDTO() : query;
        requireMerchantOwner(userId, safeQuery.getMerchantId());
        Page<MerchantSettlementRecord> page = new Page<>(PageSupport.current(safeQuery.getCurrent()), PageSupport.size(safeQuery.getSize()));
        LambdaQueryWrapper<MerchantSettlementRecord> wrapper = new LambdaQueryWrapper<MerchantSettlementRecord>()
                .eq(MerchantSettlementRecord::getMerchantId, safeQuery.getMerchantId());
        if (StringUtils.hasText(safeQuery.getType())) {
            wrapper.eq(MerchantSettlementRecord::getType, safeQuery.getType());
        }
        wrapper.orderByDesc(MerchantSettlementRecord::getCreateTime).orderByDesc(MerchantSettlementRecord::getId);
        settlementRecordMapper.selectPage(page, wrapper);
        Page<MerchantSettlementRecordVO> voPage = new Page<>(page.getCurrent(), page.getSize(), page.getTotal());
        voPage.setRecords(page.getRecords().stream().map(this::toRecordVO).toList());
        return voPage;
    }

    @Override
    @Transactional(readOnly=true,isolation=Isolation.REPEATABLE_READ)
    public Page<MerchantWithdrawVO> pageWithdraws(Long userId, MerchantWithdrawQueryDTO query) {
        MerchantWithdrawQueryDTO safeQuery = query == null ? new MerchantWithdrawQueryDTO() : query;
        requireMerchantOwner(userId, safeQuery.getMerchantId());
        return pageWithdrawsInternal(safeQuery);
    }

    @Override
    @Transactional(readOnly=true,isolation=Isolation.REPEATABLE_READ)
    public Page<MerchantWithdrawVO> pageAdminWithdraws(MerchantWithdrawQueryDTO query) {
        return pageWithdrawsInternal(query == null ? new MerchantWithdrawQueryDTO() : query);
    }

    @Override
    @Transactional(readOnly=true,isolation=Isolation.REPEATABLE_READ)
    public AdminSettlementSummaryVO getAdminSummary() {
        AdminSettlementSummaryVO summary = new AdminSettlementSummaryVO();
        applyAccountSummary(summary, merchantAccountMapper.selectAdminSummaryAccountAggregate());
        applyWithdrawSummary(summary, merchantWithdrawMapper.selectAdminSummaryWithdrawAggregate());
        applyTodaySettlementSummary(summary,
                settlementRecordMapper.selectAdminSummaryTodayAggregate(LocalDate.now().atStartOfDay()));
        if (afterSaleFunds!=null) afterSaleFunds.enrichSummary(summary);
        if (withdrawalQueries!=null && withdrawalQueries.ready()) summary.setWithdrawalOverview(withdrawalQueries.overview(null));
        return summary;
    }

    @Override
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public MerchantWithdraw applyWithdraw(Long userId, String requestNo, MerchantWithdrawApplyDTO dto) {
        if (withdrawalV2 != null) {
            MerchantWithdraw versioned = withdrawalV2.applyIfVersioned(userId, requestNo, dto);
            if (versioned != null) return versioned;
        }
        Merchant merchant = requireMerchantOwner(userId, dto.getMerchantId());
        String normalizedRequestNo = requireRequestNo(requestNo);
        BigDecimal amount = requirePositiveAmount(dto.getAmount());
        lockAccount(dto.getMerchantId());
        MerchantWithdraw existing = findWithdrawByRequestNoForUpdate(dto.getMerchantId(), normalizedRequestNo);
        if (existing != null) {
            requireSameWithdrawPayload(existing, dto, amount);
            return existing;
        }
        if (withdrawalV2 != null) withdrawalV2.requireUnrestricted(dto.getMerchantId());
        // 原子冻结可用余额，仅当余额充足时成功，防止并发超额提现。
        if (merchantAccountMapper.freezeForWithdraw(dto.getMerchantId(), amount) <= 0) {
            throw new BusinessException("可提现余额不足");
        }
        MerchantAccount account = reloadAccount(dto.getMerchantId());

        MerchantWithdraw withdraw = new MerchantWithdraw();
        withdraw.setMerchantId(dto.getMerchantId());
        withdraw.setRequestNo(normalizedRequestNo);
        withdraw.setAmount(amount);
        withdraw.setAccountName(dto.getAccountName());
        withdraw.setAccountNo(dto.getAccountNo());
        withdraw.setBankName(dto.getBankName());
        withdraw.setStatus(STATUS_PENDING);
        merchantWithdrawMapper.insert(withdraw);
        insertRecord(dto.getMerchantId(), TYPE_WITHDRAW_APPLY, amount.negate(), account.getAvailableBalance(),
                BIZ_TYPE_WITHDRAW, withdraw.getId(), "WITHDRAW_APPLY_" + withdraw.getId(), "商家申请提现");
        notifyWithdrawApplication(merchant, withdraw);
        return withdraw;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void approveWithdraw(Long id) {
        MerchantWithdraw withdraw = requirePendingWithdraw(id);
        BigDecimal amount = money(withdraw.getAmount());
        lockAccount(withdraw.getMerchantId());
        if (withdrawalV2 != null) withdrawalV2.requireLegacy(id);
        // 原子推进状态，抢不到（已被处理）则直接返回，防止并发/重复审核重复放款。
        if (merchantWithdrawMapper.updateStatusFromPending(id, STATUS_APPROVED, withdraw.getRejectReason()) <= 0) {
            return;
        }
        if (merchantAccountMapper.confirmWithdraw(withdraw.getMerchantId(), amount) <= 0) {
            throw new BusinessException("提现冻结金额不足");
        }
        MerchantAccount account = reloadAccount(withdraw.getMerchantId());
        withdraw.setStatus(STATUS_APPROVED);
        insertRecord(withdraw.getMerchantId(), TYPE_WITHDRAW_SUCCESS, amount.negate(), account.getAvailableBalance(),
                BIZ_TYPE_WITHDRAW, withdraw.getId(), "WITHDRAW_SUCCESS_" + withdraw.getId(), "管理员通过提现");
        notifyWithdrawAuditResult(withdraw, "提现申请已通过", "提现申请已通过，金额：" + amount + "元。", "INFO");
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void rejectWithdraw(Long id, String rejectReason) {
        MerchantWithdraw withdraw = requirePendingWithdraw(id);
        BigDecimal amount = money(withdraw.getAmount());
        String reason = StringUtils.hasText(rejectReason) ? rejectReason : "提现申请被驳回";
        lockAccount(withdraw.getMerchantId());
        if (withdrawalV2 != null) withdrawalV2.requireLegacy(id);
        // 原子推进状态，抢不到（已被处理）则直接返回，防止并发/重复驳回重复退款。
        if (merchantWithdrawMapper.updateStatusFromPending(id, STATUS_REJECTED, reason) <= 0) {
            return;
        }
        if (merchantAccountMapper.releaseWithdraw(withdraw.getMerchantId(), amount) <= 0) {
            throw new BusinessException("提现冻结金额不足");
        }
        BigDecimal debtOffset = BigDecimal.valueOf(afterSaleFunds == null ? 0
                : afterSaleFunds.offsetDebtFromCredit(withdraw.getMerchantId(), amount.movePointRight(2).longValueExact(),"LEGACY_RECORD:WITHDRAW_REJECT_"+withdraw.getId()), 2);
        if (debtOffset.signum() > 0 && merchantAccountMapper.deductReceivable(withdraw.getMerchantId(), debtOffset) != 1)
            throw new BusinessException("追偿抵扣失败");
        MerchantAccount account = reloadAccount(withdraw.getMerchantId());
        withdraw.setStatus(STATUS_REJECTED);
        withdraw.setRejectReason(reason);
        insertRecord(withdraw.getMerchantId(), TYPE_WITHDRAW_REJECT, amount.subtract(debtOffset), account.getAvailableBalance(),
                BIZ_TYPE_WITHDRAW, withdraw.getId(), "WITHDRAW_REJECT_" + withdraw.getId(), "管理员驳回提现");
        notifyWithdrawAuditResult(withdraw, "提现申请已驳回", "提现申请已驳回，原因：" + withdraw.getRejectReason(), "WARNING");
    }

    @Override
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public MerchantWithdrawReviewResult reviewWithdraw(Long adminId, MerchantWithdrawReviewDTO dto, boolean approve) {
        if (withdrawalV2 != null) {
            MerchantWithdrawReviewResult result = withdrawalV2.reviewIfVersioned(adminId, dto, approve);
            if (result != null) return result;
        }
        if (approve) approveWithdraw(dto.getId()); else rejectWithdraw(dto.getId(), dto.getRejectReason());
        return new MerchantWithdrawReviewResult(dto.getId(), 1, 0, approve ? STATUS_APPROVED : STATUS_REJECTED, null, null);
    }

    @Override
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public void settleOrder(SettlementOrderDTO dto) {
        BigDecimal amount = requirePositiveAmount(dto.getAmount());
        // 先锁账户行再判幂等：顺序不可颠倒。锁到手时对手事务（若有）必然已提交，
        // 其结算流水对本事务可见，重复请求会在下一行直接返回，钱一分都不会多加。
        lockAccount(dto.getMerchantId());
        if (afterSaleFunds != null) afterSaleFunds.requireLegacyOrder(dto.getOrderId());
        if (findRecordByRequestNo(dto.getRequestNo()) != null) {
            return;
        }
        // 退款流水也可能是零金额的取消记录；按订单判断，不能依赖某次投递的 requestNo。
        if (settlementRecordMapper.selectOrderRecordForUpdate(dto.getMerchantId(), dto.getOrderId(), TYPE_ORDER_REFUND) != null
                || settlementRecordMapper.selectOrderRecordForUpdate(dto.getMerchantId(), dto.getOrderId(), TYPE_ORDER_SETTLE) != null) {
            return;
        }
        BigDecimal debtOffset = BigDecimal.valueOf(afterSaleFunds == null ? 0
                : afterSaleFunds.offsetDebtFromCredit(dto.getMerchantId(), amount.movePointRight(2).longValueExact(),"LEGACY_RECORD:"+dto.getRequestNo()), 2);
        merchantAccountMapper.settle(dto.getMerchantId(), amount);
        if (debtOffset.signum() > 0 && merchantAccountMapper.deductReceivable(dto.getMerchantId(), debtOffset) != 1)
            throw new BusinessException("追偿抵扣失败");
        MerchantAccount account = reloadAccount(dto.getMerchantId());
        // uk_request_no 是最后一道防线（跨商户的并发不共享上面的账户锁时理论上仍可能撞）。
        // 这里必须抛异常触发回滚，【不能】按"重复即幂等成功"吞掉：
        // 走到这一行时 settle() 已经把钱加进可用余额了，吞掉冲突会提交成
        // 「余额加了两次、流水只有一条」的账实不符。回滚才能把多加的那笔撤回。
        try {
            insertRecord(dto.getMerchantId(), TYPE_ORDER_SETTLE, amount.subtract(debtOffset), account.getAvailableBalance(),
                    BIZ_TYPE_ORDER, dto.getOrderId(), dto.getRequestNo(), "订单完成结算：" + safeOrderNo(dto));
        } catch (DuplicateKeyException ex) {
            throw new BusinessException("订单结算已处理");
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public void reverseOrder(SettlementOrderDTO dto) {
        BigDecimal amount = requirePositiveAmount(dto.getAmount());
        // 与 settleOrder 同理：先锁账户行，再做幂等与前置判断，避免并发下重复扣回。
        MerchantAccount account = lockAccount(dto.getMerchantId());
        if (afterSaleFunds != null) afterSaleFunds.requireLegacyOrder(dto.getOrderId());
        if (findRecordByRequestNo(dto.getRequestNo()) != null) {
            return;
        }
        if (settlementRecordMapper.selectOrderRecordForUpdate(dto.getMerchantId(), dto.getOrderId(), TYPE_ORDER_REFUND) != null) {
            return;
        }
        BigDecimal change = BigDecimal.ZERO;
        String remark = "订单退款取消结算：" + safeOrderNo(dto);
        if (settlementRecordMapper.selectOrderRecordForUpdate(dto.getMerchantId(), dto.getOrderId(), TYPE_ORDER_SETTLE) != null) {
            if (merchantAccountMapper.reverse(dto.getMerchantId(), amount) <= 0) {
                throw new BusinessException("商家可用余额不足，无法冲回");
            }
            account = reloadAccount(dto.getMerchantId());
            change = amount.negate();
            remark = "订单退款冲回：" + safeOrderNo(dto);
        }
        // 尚未结算也要持久化退款终态，后到的完成事件才不会重新入账。
        // 同 settleOrder：此时余额已扣回，冲突必须回滚而非当成幂等成功。
        try {
            insertRecord(dto.getMerchantId(), TYPE_ORDER_REFUND, change, account.getAvailableBalance(),
                    BIZ_TYPE_ORDER, dto.getOrderId(), dto.getRequestNo(), remark);
        } catch (DuplicateKeyException ex) {
            throw new BusinessException("订单冲回已处理");
        }
    }

    private Page<MerchantWithdrawVO> pageWithdrawsInternal(MerchantWithdrawQueryDTO query) {
        if (withdrawalQueries!=null && withdrawalQueries.ready()) return withdrawalQueries.page(query);
        if (StringUtils.hasText(query.getQueue()) && !"ALL".equals(query.getQueue())) throw new BusinessException(400,"新版提现队列查询能力未安装");
        Page<MerchantWithdraw> page = new Page<>(PageSupport.current(query.getCurrent()), PageSupport.size(query.getSize()));
        LambdaQueryWrapper<MerchantWithdraw> wrapper = new LambdaQueryWrapper<>();
        if (query.getMerchantId() != null) {
            wrapper.eq(MerchantWithdraw::getMerchantId, query.getMerchantId());
        }
        if (StringUtils.hasText(query.getStatus())) {
            wrapper.eq(MerchantWithdraw::getStatus, query.getStatus());
        }
        wrapper.orderByDesc(MerchantWithdraw::getCreateTime).orderByDesc(MerchantWithdraw::getId);
        merchantWithdrawMapper.selectPage(page, wrapper);
        Page<MerchantWithdrawVO> voPage = new Page<>(page.getCurrent(), page.getSize(), page.getTotal());
        voPage.setRecords(page.getRecords().stream().map(this::toWithdrawVO).toList());
        return voPage;
    }

    private void applyAccountSummary(
            AdminSettlementSummaryVO summary,
            AdminSettlementSummaryAggregate aggregate
    ) {
        if (aggregate == null) {
            return;
        }
        summary.setTotalAvailableBalance(money(aggregate.getTotalAvailableBalance()));
        summary.setTotalPendingBalance(money(aggregate.getTotalPendingBalance()));
        summary.setTotalSettledAmount(money(aggregate.getTotalSettledAmount()));
        summary.setTotalWithdrawnAmount(money(aggregate.getTotalWithdrawnAmount()));
    }

    private void applyWithdrawSummary(
            AdminSettlementSummaryVO summary,
            AdminSettlementSummaryAggregate aggregate
    ) {
        if (aggregate == null) {
            return;
        }
        summary.setPendingWithdrawCount(longValue(aggregate.getPendingWithdrawCount()));
        summary.setPendingWithdrawAmount(money(aggregate.getPendingWithdrawAmount()));
        summary.setApprovedWithdrawCount(longValue(aggregate.getApprovedWithdrawCount()));
        summary.setApprovedWithdrawAmount(money(aggregate.getApprovedWithdrawAmount()));
        summary.setRejectedWithdrawCount(longValue(aggregate.getRejectedWithdrawCount()));
    }

    private void applyTodaySettlementSummary(
            AdminSettlementSummaryVO summary,
            AdminSettlementSummaryAggregate aggregate
    ) {
        if (aggregate == null) {
            return;
        }
        summary.setTodaySettlementAmount(money(aggregate.getTodaySettlementAmount()));
        summary.setTodayRefundAmount(money(aggregate.getTodayRefundAmount()));
    }

    private Merchant requireMerchantOwner(Long userId, Long merchantId) {
        Merchant merchant = merchantMapper.selectById(merchantId);
        if (merchant == null || merchant.getStatus() == null || merchant.getStatus() != 1 || !userId.equals(merchant.getUserId())) {
            throw new BusinessException("店铺不存在或无权操作");
        }
        return merchant;
    }

    private MerchantWithdraw requirePendingWithdraw(Long id) {
        MerchantWithdraw withdraw = merchantWithdrawMapper.selectById(id);
        if (withdraw == null) {
            throw new BusinessException("提现申请不存在");
        }
        if (!STATUS_PENDING.equals(withdraw.getStatus())) {
            throw new BusinessException("当前提现状态不可审核");
        }
        return withdraw;
    }

    /**
     * 锁定商户资金账户行，作为结算/冲回的串行化锚点；账户不存在时先建。
     *
     * <p>先锁账户再判断订单状态，保证取消记录与入账互斥。订单流水使用当前读，
     * 加入已有 RR 事务时也不依赖调用方建立的快照。
     * 订单事务使用 READ_COMMITTED，空流水查询不加间隙锁，避免不同账户插入流水时死锁。
     */
    private MerchantAccount lockAccount(Long merchantId) {
        merchantAccountMapper.ensureExists(merchantId);
        MerchantAccount account=merchantAccountMapper.selectByIdForUpdate(merchantId);
        if (afterSaleFunds!=null) afterSaleFunds.beginLedger(merchantId);
        return account;
    }

    /**
     * 原子更新后回读账户快照，用于写入流水的 balance_after，避免依赖更新前的内存旧值。
     * 纯读操作，不做插入（行已由前置 lockAccount 保证存在）。
     */
    private MerchantAccount reloadAccount(Long merchantId) {
        MerchantAccount account = merchantAccountMapper.selectById(merchantId);
        if (account == null) {
            return zeroAccount(merchantId);
        }
        normalizeAccount(account);
        return account;
    }

    private MerchantAccount zeroAccount(Long merchantId) {
        MerchantAccount account = new MerchantAccount();
        account.setMerchantId(merchantId);
        account.setAvailableBalance(BigDecimal.ZERO);
        account.setPendingBalance(BigDecimal.ZERO);
        account.setSettledAmount(BigDecimal.ZERO);
        account.setWithdrawnAmount(BigDecimal.ZERO);
        return account;
    }

    private void normalizeAccount(MerchantAccount account) {
        account.setAvailableBalance(money(account.getAvailableBalance()));
        account.setPendingBalance(money(account.getPendingBalance()));
        account.setSettledAmount(money(account.getSettledAmount()));
        account.setWithdrawnAmount(money(account.getWithdrawnAmount()));
    }

    private MerchantSettlementRecord findRecordByRequestNo(String requestNo) {
        if (!StringUtils.hasText(requestNo)) {
            return null;
        }
        return settlementRecordMapper.selectOne(new LambdaQueryWrapper<MerchantSettlementRecord>()
                .eq(MerchantSettlementRecord::getRequestNo, requestNo));
    }

    private MerchantWithdraw findWithdrawByRequestNoForUpdate(Long merchantId, String requestNo) {
        return merchantWithdrawMapper.selectOne(new LambdaQueryWrapper<MerchantWithdraw>()
                .eq(MerchantWithdraw::getMerchantId, merchantId)
                .eq(MerchantWithdraw::getRequestNo, requestNo)
                .last("FOR UPDATE"));
    }

    private void requireSameWithdrawPayload(
            MerchantWithdraw existing,
            MerchantWithdrawApplyDTO dto,
            BigDecimal amount
    ) {
        boolean samePayload = money(existing.getAmount()).compareTo(amount) == 0
                && Objects.equals(existing.getAccountName(), dto.getAccountName())
                && Objects.equals(existing.getAccountNo(), dto.getAccountNo())
                && Objects.equals(existing.getBankName(), dto.getBankName());
        if (!samePayload) {
            throw new BusinessException(409, "幂等请求号已用于其他提现申请");
        }
    }

    private String requireRequestNo(String requestNo) {
        if (!StringUtils.hasText(requestNo)) {
            throw new BusinessException("缺少提现幂等请求号");
        }
        String normalized = requestNo.trim();
        if (normalized.length() > 80) {
            throw new BusinessException("提现幂等请求号不能超过80个字符");
        }
        return normalized;
    }

    private void insertRecord(
            Long merchantId,
            String type,
            BigDecimal amount,
            BigDecimal balanceAfter,
            String bizType,
            Long bizId,
            String requestNo,
            String remark
    ) {
        MerchantSettlementRecord record = new MerchantSettlementRecord();
        record.setMerchantId(merchantId);
        record.setType(type);
        record.setAmount(amount);
        record.setBalanceAfter(balanceAfter);
        record.setBizType(bizType);
        record.setBizId(bizId);
        record.setRequestNo(requestNo);
        record.setRemark(remark);
        record.setCreateTime(LocalDateTime.now());
        settlementRecordMapper.insert(record);
        if (afterSaleFunds!=null) afterSaleFunds.moneyLedger(merchantId,"LEGACY_RECORD:"+requestNo,type,"ORDER".equals(bizType)?bizId:null);
    }

    private BigDecimal requirePositiveAmount(BigDecimal amount) {
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BusinessException("金额必须大于0");
        }
        BigDecimal normalized;
        try {
            normalized = amount.setScale(2, RoundingMode.UNNECESSARY);
        } catch (ArithmeticException ex) {
            throw new BusinessException("金额最多保留2位小数");
        }
        if (normalized.compareTo(new BigDecimal("99999999.99")) > 0) {
            throw new BusinessException("金额不能超过99999999.99");
        }
        return normalized;
    }

    private BigDecimal money(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }

    private long longValue(Long value) {
        return value == null ? 0L : value;
    }

    private MerchantAccountVO toAccountVO(MerchantAccount account) {
        normalizeAccount(account);
        MerchantAccountVO vo = new MerchantAccountVO();
        vo.setMerchantId(account.getMerchantId());
        vo.setAvailableBalance(account.getAvailableBalance());
        vo.setPendingBalance(account.getPendingBalance());
        vo.setSettledAmount(account.getSettledAmount());
        vo.setWithdrawnAmount(account.getWithdrawnAmount());
        return vo;
    }

    private MerchantSettlementRecordVO toRecordVO(MerchantSettlementRecord record) {
        MerchantSettlementRecordVO vo = new MerchantSettlementRecordVO();
        vo.setId(record.getId());
        vo.setMerchantId(record.getMerchantId());
        vo.setType(record.getType());
        vo.setAmount(record.getAmount());
        vo.setBalanceAfter(record.getBalanceAfter());
        vo.setBizType(record.getBizType());
        vo.setBizId(record.getBizId());
        vo.setRequestNo(record.getRequestNo());
        vo.setRemark(record.getRemark());
        vo.setCreateTime(record.getCreateTime());
        return vo;
    }

    private MerchantWithdrawVO toWithdrawVO(MerchantWithdraw withdraw) {
        MerchantWithdrawVO vo = new MerchantWithdrawVO();
        vo.setId(withdraw.getId());
        vo.setMerchantId(withdraw.getMerchantId());
        vo.setRequestNo(withdraw.getRequestNo());
        vo.setAmount(withdraw.getAmount());
        vo.setAccountName(withdraw.getAccountName());
        vo.setAccountNo(withdraw.getAccountNo());
        vo.setBankName(withdraw.getBankName());
        vo.setStatus(withdraw.getStatus());
        vo.setRejectReason(withdraw.getRejectReason());
        vo.setCreateTime(withdraw.getCreateTime());
        vo.setUpdateTime(withdraw.getUpdateTime());
        if (withdrawalV2 != null) withdrawalV2.enrich(vo);
        else {
            vo.setAccountNo(MerchantWithdrawalCoordinator.mask(vo.getAccountNo()));
            vo.setAccountName(MerchantWithdrawalCoordinator.maskName(vo.getAccountName()));
            vo.setPaymentExplanation(STATUS_APPROVED.equals(vo.getStatus()) ? "历史审核通过，付款待核实" : "历史提现申请");
        }
        return vo;
    }

    private String safeOrderNo(SettlementOrderDTO dto) {
        return StringUtils.hasText(dto.getOrderNo()) ? dto.getOrderNo() : String.valueOf(dto.getOrderId());
    }

    private void notifyWithdrawApplication(Merchant merchant, MerchantWithdraw withdraw) {
        NotificationCreateDTO notification = new NotificationCreateDTO();
        notification.setReceiverType("ADMIN");
        notification.setCategory("WITHDRAW");
        notification.setTitle("新的提现申请");
        notification.setContent("商家「" + merchant.getShopName() + "」提交提现申请，金额：" + withdraw.getAmount() + "元。");
        notification.setBizType("WITHDRAW");
        notification.setBizId(withdraw.getId());
        notification.setLevel("WARNING");
        notificationPublisher.enqueue(notification);
    }

    private void notifyWithdrawAuditResult(MerchantWithdraw withdraw, String title, String content, String level) {
        Merchant merchant = merchantMapper.selectById(withdraw.getMerchantId());
        if (merchant == null || merchant.getUserId() == null) {
            throw new IllegalStateException("提现商家不存在，无法创建通知: " + withdraw.getMerchantId());
        }
        NotificationCreateDTO notification = new NotificationCreateDTO();
        notification.setReceiverType("MERCHANT");
        notification.setReceiverId(merchant.getUserId());
        notification.setCategory("WITHDRAW");
        notification.setTitle(title);
        notification.setContent(content);
        notification.setBizType("WITHDRAW");
        notification.setBizId(withdraw.getId());
        notification.setLevel(level);
        notificationPublisher.enqueue(notification);
    }

}
