package com.foodorder.merchant.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.foodorder.common.exception.BusinessException;
import com.foodorder.common.settlement.SettlementRule;
import com.foodorder.merchant.config.MerchantAfterSaleCapabilities;
import com.foodorder.merchant.dto.SettlementAdjustmentDTO;
import com.foodorder.merchant.dto.SettlementBaselineDTO;
import com.foodorder.merchant.dto.SettlementHoldDTO;
import com.foodorder.merchant.entity.MerchantAccount;
import com.foodorder.merchant.entity.MerchantAfterSaleAccount;
import com.foodorder.merchant.entity.MerchantOrderIncome;
import com.foodorder.merchant.entity.MerchantReceivable;
import com.foodorder.merchant.entity.MerchantSettlementAdjustment;
import com.foodorder.merchant.entity.MerchantSettlementHold;
import com.foodorder.merchant.entity.MerchantSettlementRecord;
import com.foodorder.merchant.mapper.MerchantAccountMapper;
import com.foodorder.merchant.mapper.MerchantAfterSaleAccountMapper;
import com.foodorder.merchant.mapper.MerchantOrderIncomeMapper;
import com.foodorder.merchant.mapper.MerchantReceivableMapper;
import com.foodorder.merchant.mapper.MerchantSettlementAdjustmentMapper;
import com.foodorder.merchant.mapper.MerchantSettlementHoldMapper;
import com.foodorder.merchant.mapper.MerchantSettlementRecordMapper;
import com.foodorder.merchant.vo.AdminSettlementSummaryVO;
import com.foodorder.merchant.vo.MerchantAccountVO;
import com.foodorder.merchant.vo.SettlementAdjustmentVO;
import com.foodorder.merchant.vo.SettlementHoldVO;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/** 所有现金操作与提现共享账户锚点；未收到基准时只保存调整事实，不借用其他订单收入。 */
@Service
public class MerchantAfterSaleFundsService {
    public static final String RULE = "ZERO_COMMISSION_SUBSIDY_TO_MERCHANT_V1";
    private final MerchantAccountMapper accounts;
    private final MerchantAfterSaleAccountMapper afterSaleAccounts;
    private final MerchantOrderIncomeMapper incomes;
    private final MerchantSettlementHoldMapper holds;
    private final MerchantSettlementAdjustmentMapper adjustments;
    private final MerchantReceivableMapper receivables;
    private final MerchantSettlementRecordMapper records;
    private final TransactionTemplate transactions;
    private final boolean ready;
    private final MerchantSettlementV2FundsService settlementV2;
    private final MerchantFundLedgerService fundLedger;

    @Autowired
    public MerchantAfterSaleFundsService(
            MerchantAccountMapper accounts,
            MerchantAfterSaleAccountMapper afterSaleAccounts,
            MerchantOrderIncomeMapper incomes,
            MerchantSettlementHoldMapper holds,
            MerchantSettlementAdjustmentMapper adjustments,
            MerchantReceivableMapper receivables,
            MerchantSettlementRecordMapper records,
            PlatformTransactionManager manager,
            MerchantAfterSaleCapabilities capabilities,
            MerchantSettlementV2FundsService settlementV2,
            MerchantFundLedgerService fundLedger) {
        this(
                accounts,
                afterSaleAccounts,
                incomes,
                holds,
                adjustments,
                receivables,
                records,
                manager,
                capabilities.ready(),
                settlementV2,
                fundLedger);
    }

    public MerchantAfterSaleFundsService(
            MerchantAccountMapper accounts,
            MerchantAfterSaleAccountMapper afterSaleAccounts,
            MerchantOrderIncomeMapper incomes,
            MerchantSettlementHoldMapper holds,
            MerchantSettlementAdjustmentMapper adjustments,
            MerchantReceivableMapper receivables,
            MerchantSettlementRecordMapper records,
            PlatformTransactionManager manager,
            MerchantAfterSaleCapabilities capabilities) {
        this(
                accounts,
                afterSaleAccounts,
                incomes,
                holds,
                adjustments,
                receivables,
                records,
                manager,
                capabilities.ready());
    }

    public MerchantAfterSaleFundsService(
            MerchantAccountMapper accounts,
            MerchantAfterSaleAccountMapper afterSaleAccounts,
            MerchantOrderIncomeMapper incomes,
            MerchantSettlementHoldMapper holds,
            MerchantSettlementAdjustmentMapper adjustments,
            MerchantReceivableMapper receivables,
            MerchantSettlementRecordMapper records,
            PlatformTransactionManager manager,
            boolean ready) {
        this(
                accounts,
                afterSaleAccounts,
                incomes,
                holds,
                adjustments,
                receivables,
                records,
                manager,
                ready,
                null,
                null);
    }

    public MerchantAfterSaleFundsService(
            MerchantAccountMapper accounts,
            MerchantAfterSaleAccountMapper afterSaleAccounts,
            MerchantOrderIncomeMapper incomes,
            MerchantSettlementHoldMapper holds,
            MerchantSettlementAdjustmentMapper adjustments,
            MerchantReceivableMapper receivables,
            MerchantSettlementRecordMapper records,
            PlatformTransactionManager manager,
            boolean ready,
            MerchantSettlementV2FundsService settlementV2,
            MerchantFundLedgerService fundLedger) {
        this.accounts = accounts;
        this.afterSaleAccounts = afterSaleAccounts;
        this.incomes = incomes;
        this.holds = holds;
        this.adjustments = adjustments;
        this.receivables = receivables;
        this.records = records;
        this.ready = ready;
        this.settlementV2 = settlementV2;
        this.fundLedger = fundLedger;
        transactions = new TransactionTemplate(manager);
        transactions.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
    }

    public void baseline(SettlementBaselineDTO command) {
        if (SettlementRule.isD(command.ruleVersion())) {
            requireSettlementV2();
            settlementV2.baseline(command);
            return;
        }
        requireReady();
        identity(
                command.merchantId(),
                command.orderId(),
                command.requestNo(),
                command.ruleVersion());
        long original = Math.addExact(cents(command.userPaid()), cents(command.platformSubsidy()));
        String digest =
                hash(
                        List.of(
                                command.merchantId(),
                                command.orderId(),
                                command.requestNo(),
                                command.ruleVersion(),
                                cents(command.userPaid()),
                                cents(command.platformSubsidy())));
        transactions.executeWithoutResult(
                tx -> {
                    MerchantAccount account = lockAccount(command.merchantId());
                    MerchantAfterSaleAccount sidecar = sidecar(command.merchantId());
                    MerchantOrderIncome income =
                            income(
                                    command.merchantId(),
                                    command.orderId(),
                                    command.ruleVersion(),
                                    original);
                    if (Boolean.TRUE.equals(income.getBaselineReceived())) {
                        require(Objects.equals(income.getBaselineDigest(), digest), "结算基准请求变参");
                        return;
                    }
                    long net = original - income.getAdjustedCents();
                    long frozen = 0;
                    for (MerchantSettlementHold hold : holds.lockOrder(command.orderId())) {
                        if (!"PENDING_BASELINE".equals(hold.getStatus())) continue;
                        require(hold.getRiskCents() <= net - frozen, "累计售后风险超过收入基准");
                        hold.setFrozenCents(hold.getRiskCents());
                        hold.setStatus("FROZEN");
                        hold.setUpdateTime(now());
                        require(holds.updateById(hold) == 1, "售后冻结更新失败");
                        frozen += hold.getRiskCents();
                    }
                    long offset =
                            offsetDebt(sidecar, net - frozen, "BASELINE:" + command.requestNo());
                    long cash = net - frozen - offset;
                    sidecar.setFrozenCents(sidecar.getFrozenCents() + frozen);
                    saveSidecar(sidecar);
                    changeAccount(account, cash, net);
                    income.setBaselineReceived(true);
                    income.setBaselineRequestNo(command.requestNo());
                    income.setBaselineDigest(digest);
                    income.setCashCreditCents(cash);
                    income.setFrozenCreditCents(frozen);
                    income.setDebtOffsetCents(
                            offset
                                    - (fundLedger == null
                                            ? 0
                                            : fundLedger.reserved(
                                                    command.merchantId(),
                                                    "BASELINE:" + command.requestNo())));
                    income.setUpdateTime(now());
                    require(incomes.updateById(income) == 1, "结算基准保存失败");
                    ledger(
                            command.merchantId(),
                            command.orderId(),
                            "C_BASELINE",
                            cash,
                            account,
                            "BASELINE",
                            command.requestNo());
                    moneyLedger(
                            command.merchantId(),
                            "BASELINE:" + command.requestNo(),
                            "C_BASELINE",
                            command.orderId());
                });
    }

    public SettlementHoldVO freeze(SettlementHoldDTO command) {
        return hold(command, false);
    }

    public SettlementHoldVO release(SettlementHoldDTO command) {
        return hold(command, true);
    }

    private SettlementHoldVO hold(SettlementHoldDTO command, boolean release) {
        if (SettlementRule.isD(command.ruleVersion())) {
            requireSettlementV2();
            return settlementV2.hold(command, release);
        }
        requireReady();
        identity(
                command.merchantId(),
                command.orderId(),
                command.requestNo(),
                command.ruleVersion());
        saleNo(command.afterSaleNo());
        long original = cents(command.baseline()), risk = cents(command.amount());
        require(risk <= original, "冻结风险超过原收入");
        return transactions.execute(
                tx -> {
                    MerchantAccount account = lockAccount(command.merchantId());
                    MerchantAfterSaleAccount sidecar = sidecar(command.merchantId());
                    MerchantOrderIncome income =
                            income(
                                    command.merchantId(),
                                    command.orderId(),
                                    command.ruleVersion(),
                                    original);
                    List<MerchantSettlementHold> ordered = holds.lockOrder(command.orderId());
                    MerchantSettlementHold hold =
                            holds.selectOne(
                                    new LambdaQueryWrapper<MerchantSettlementHold>()
                                            .eq(
                                                    MerchantSettlementHold::getHoldNo,
                                                    command.afterSaleNo())
                                            .last("FOR UPDATE"));
                    if (hold != null) {
                        require(
                                Objects.equals(hold.getMerchantId(), command.merchantId())
                                        && Objects.equals(hold.getOrderId(), command.orderId())
                                        && hold.getRiskCents() == risk,
                                "冻结号已绑定其他方案");
                        String request =
                                release ? hold.getReleaseRequestNo() : hold.getFreezeRequestNo();
                        require(
                                request == null || request.equals(command.requestNo()),
                                "冻结动作请求号已变化");
                        if (request != null) return MerchantAfterSaleVoMapper.INSTANCE.hold(hold);
                    } else {
                        hold = new MerchantSettlementHold();
                        hold.setHoldNo(command.afterSaleNo());
                        hold.setOrderId(command.orderId());
                        hold.setMerchantId(command.merchantId());
                        hold.setRiskCents(risk);
                        hold.setFrozenCents(0L);
                        hold.setCreateTime(now());
                    }
                    if (release) {
                        hold.setReleaseRequestNo(command.requestNo());
                        if (!"CONSUMED".equals(hold.getStatus())) {
                            long cash = hold.getFrozenCents();
                            hold.setFrozenCents(0L);
                            hold.setStatus("RELEASED");
                            sidecar.setFrozenCents(sidecar.getFrozenCents() - cash);
                            long offset =
                                    offsetDebt(sidecar, cash, "RELEASE:" + command.requestNo());
                            changeAccount(account, cash - offset, 0);
                            ledger(
                                    command.merchantId(),
                                    command.orderId(),
                                    "C_HOLD_RELEASE",
                                    cash - offset,
                                    account,
                                    "RELEASE",
                                    command.requestNo());
                        }
                    } else {
                        hold.setFreezeRequestNo(command.requestNo());
                        if (!Set.of("RELEASED", "CONSUMED")
                                .contains(Objects.toString(hold.getStatus(), ""))) {
                            long active =
                                    ordered.stream()
                                            .filter(
                                                    h ->
                                                            !Set.of("RELEASED", "CONSUMED")
                                                                    .contains(h.getStatus()))
                                            .mapToLong(MerchantSettlementHold::getRiskCents)
                                            .sum();
                            require(
                                    income.getAdjustedCents() + active + risk <= original,
                                    "累计售后风险超过原收入");
                            if (!Boolean.TRUE.equals(income.getBaselineReceived()))
                                hold.setStatus("PENDING_BASELINE");
                            else {
                                long cash = Math.min(cents(account.getAvailableBalance()), risk);
                                hold.setFrozenCents(cash);
                                hold.setStatus(cash == risk ? "FROZEN" : "SHORTFALL");
                                sidecar.setFrozenCents(sidecar.getFrozenCents() + cash);
                                changeAccount(account, -cash, 0);
                                ledger(
                                        command.merchantId(),
                                        command.orderId(),
                                        "C_HOLD_FREEZE",
                                        -cash,
                                        account,
                                        "FREEZE",
                                        command.requestNo());
                            }
                        }
                    }
                    saveSidecar(sidecar);
                    hold.setUpdateTime(now());
                    if (ordered.stream()
                            .anyMatch(h -> h.getHoldNo().equals(command.afterSaleNo()))) {
                        require(holds.updateById(hold) == 1, "售后冻结更新失败");
                    } else require(holds.insert(hold) == 1, "售后冻结保存失败");
                    moneyLedger(
                            command.merchantId(),
                            (release ? "RELEASE:" : "FREEZE:") + command.requestNo(),
                            release ? "C_HOLD_RELEASE" : "C_HOLD_FREEZE",
                            command.orderId());
                    return MerchantAfterSaleVoMapper.INSTANCE.hold(hold);
                });
    }

    public SettlementAdjustmentVO adjust(SettlementAdjustmentDTO command) {
        if (SettlementRule.isD(command.ruleVersion())) {
            requireSettlementV2();
            return settlementV2.adjust(command);
        }
        requireReady();
        identity(
                command.merchantId(),
                command.orderId(),
                command.requestNo(),
                command.ruleVersion());
        saleNo(command.afterSaleNo());
        long original = cents(command.baseline()), user = cents(command.userRefund());
        long subsidy = cents(command.platformSubsidyWithdrawal()),
                amount = Math.addExact(user, subsidy);
        String digest =
                hash(
                        List.of(
                                command.merchantId(),
                                command.orderId(),
                                command.afterSaleNo(),
                                command.requestNo(),
                                command.ruleVersion(),
                                original,
                                user,
                                subsidy));
        return transactions.execute(
                tx -> {
                    MerchantAccount account = lockAccount(command.merchantId());
                    MerchantAfterSaleAccount sidecar = sidecar(command.merchantId());
                    MerchantOrderIncome income =
                            income(
                                    command.merchantId(),
                                    command.orderId(),
                                    command.ruleVersion(),
                                    original);
                    MerchantSettlementHold hold =
                            holds.lockOrder(command.orderId()).stream()
                                    .filter(h -> h.getHoldNo().equals(command.afterSaleNo()))
                                    .findFirst()
                                    .orElse(null);
                    MerchantSettlementAdjustment previous =
                            adjustments.selectOne(
                                    new LambdaQueryWrapper<MerchantSettlementAdjustment>()
                                            .eq(
                                                    MerchantSettlementAdjustment::getAfterSaleNo,
                                                    command.afterSaleNo())
                                            .last("FOR UPDATE"));
                    if (previous != null) {
                        require(previous.getRequestDigest().equals(digest), "售后调整请求变参");
                        return MerchantAfterSaleVoMapper.INSTANCE.adjustment(previous);
                    }
                    require(
                            hold != null
                                    && hold.getRiskCents() == amount
                                    && !Set.of("RELEASED", "CONSUMED").contains(hold.getStatus()),
                            "对应冻结事实未确认或已释放");
                    require(income.getAdjustedCents() + amount <= original, "累计调整超过原收入");
                    long frozen = hold.getFrozenCents(), cash = 0, debt = 0;
                    boolean before = !Boolean.TRUE.equals(income.getBaselineReceived());
                    if (!before) {
                        cash = Math.min(cents(account.getAvailableBalance()), amount - frozen);
                        debt = amount - frozen - cash;
                        changeAccount(account, -cash, -amount);
                        sidecar.setFrozenCents(sidecar.getFrozenCents() - frozen);
                        sidecar.setDebtCents(sidecar.getDebtCents() + debt);
                    }
                    hold.setFrozenCents(0L);
                    hold.setStatus("CONSUMED");
                    hold.setUpdateTime(now());
                    require(holds.updateById(hold) == 1, "冻结消费失败");
                    saveSidecar(sidecar);
                    income.setAdjustedCents(income.getAdjustedCents() + amount);
                    income.setUpdateTime(now());
                    require(incomes.updateById(income) == 1, "调整累计保存失败");
                    MerchantSettlementAdjustment adjustment = new MerchantSettlementAdjustment();
                    adjustment.setAfterSaleNo(command.afterSaleNo());
                    adjustment.setOrderId(command.orderId());
                    adjustment.setMerchantId(command.merchantId());
                    adjustment.setRequestNo(command.requestNo());
                    adjustment.setRequestDigest(digest);
                    adjustment.setUserRefundCents(user);
                    adjustment.setSubsidyWithdrawalCents(subsidy);
                    adjustment.setAdjustmentCents(amount);
                    adjustment.setAvailableDebitCents(cash);
                    adjustment.setFrozenConsumedCents(frozen);
                    adjustment.setDebtAddedCents(debt);
                    adjustment.setBeforeBaseline(before);
                    adjustment.setCreateTime(now());
                    require(adjustments.insert(adjustment) == 1, "调整事实保存失败");
                    if (debt > 0) {
                        MerchantReceivable source = new MerchantReceivable();
                        source.setAdjustmentId(adjustment.getId());
                        source.setMerchantId(command.merchantId());
                        source.setOriginalCents(debt);
                        source.setRemainingCents(debt);
                        source.setCreateTime(now());
                        source.setUpdateTime(now());
                        require(receivables.insert(source) == 1, "追偿来源保存失败");
                    }
                    ledger(
                            command.merchantId(),
                            command.orderId(),
                            "C_ADJUSTMENT",
                            -cash,
                            account,
                            "ADJUST",
                            command.requestNo());
                    moneyLedger(
                            command.merchantId(),
                            "ADJUST:" + command.requestNo(),
                            "C_ADJUSTMENT",
                            command.orderId());
                    return MerchantAfterSaleVoMapper.INSTANCE.adjustment(adjustment);
                });
    }

    public void requireLegacyOrder(Long orderId) {
        if (ready
                && incomes.selectOne(
                                new LambdaQueryWrapper<MerchantOrderIncome>()
                                        .eq(MerchantOrderIncome::getOrderId, orderId)
                                        .last("FOR UPDATE"))
                        != null) throw new BusinessException("订单已固定增量结算协议");
    }

    /** 调用方须已持有 merchant_account 锁；老收入同样抵扣已有追偿，不能形成可提现绕过。 */
    public long offsetDebtFromCredit(Long merchantId, long credit) {
        if (fundLedger != null && fundLedger.ready())
            throw new BusinessException(409, "追偿抵扣必须携带原收入来源");
        return offsetDebtFromCredit(merchantId, credit, "LEGACY_UNVERSIONED");
    }

    public long offsetDebtFromCredit(Long merchantId, long credit, String sourceKey) {
        return ready ? offsetDebtAndSave(merchantId, credit, sourceKey) : 0;
    }

    private long offsetDebtAndSave(Long merchantId, long credit, String sourceKey) {
        MerchantAfterSaleAccount sidecar = sidecar(merchantId);
        long offset = offsetDebt(sidecar, credit, sourceKey);
        saveSidecar(sidecar);
        return offset;
    }

    private long offsetDebt(MerchantAfterSaleAccount sidecar, long credit, String sourceKey) {
        long remaining = Math.min(credit, sidecar.getDebtCents()), offset = remaining;
        if (remaining == 0) return 0;
        for (MerchantReceivable source : receivables.lockOutstanding(sidecar.getMerchantId())) {
            long applied = Math.min(remaining, source.getRemainingCents());
            source.setRemainingCents(source.getRemainingCents() - applied);
            source.setUpdateTime(now());
            require(receivables.updateById(source) == 1, "追偿抵扣失败");
            remaining -= applied;
            if (fundLedger != null)
                fundLedger.offset(sidecar.getMerchantId(), source.getId(), sourceKey, applied);
            if (remaining == 0) break;
        }
        // 超过单批 500 来源的部分留待后续收入，避免无界扫描及伪造抵扣。
        offset -= remaining;
        sidecar.setDebtCents(sidecar.getDebtCents() - offset);
        long reserved =
                fundLedger == null
                        ? 0
                        : fundLedger.reserve(
                                sidecar.getMerchantId(),
                                sourceKey,
                                credit - offset,
                                sidecar.getDebtCents());
        return offset + reserved;
    }

    public MerchantAccountVO enrich(MerchantAccountVO view) {
        if (fundLedger != null) fundLedger.enrich(view);
        if (ready) {
            MerchantAfterSaleAccount sidecar = afterSaleAccounts.selectById(view.getMerchantId());
            if (sidecar != null) {
                view.setAfterSaleFrozenAmount(money(sidecar.getFrozenCents()));
                view.setReceivableAmount(money(sidecar.getDebtCents()));
            }
        }
        return view;
    }

    public void enrichSummary(AdminSettlementSummaryVO view) {
        if (fundLedger != null) fundLedger.enrich(view);
    }

    private MerchantOrderIncome income(Long merchantId, Long orderId, String rule, long baseline) {
        MerchantOrderIncome income =
                incomes.selectOne(
                        new LambdaQueryWrapper<MerchantOrderIncome>()
                                .eq(MerchantOrderIncome::getOrderId, orderId)
                                .last("FOR UPDATE"));
        if (income != null) {
            require(
                    income.getMerchantId().equals(merchantId)
                            && income.getRuleVersion().equals(rule)
                            && income.getBaselineCents() == baseline,
                    "订单收入身份或基准已变化");
            return income;
        }
        require(
                records.selectList(
                                new LambdaQueryWrapper<MerchantSettlementRecord>()
                                        .eq(MerchantSettlementRecord::getBizType, "ORDER")
                                        .eq(MerchantSettlementRecord::getBizId, orderId)
                                        .in(
                                                MerchantSettlementRecord::getType,
                                                "ORDER_SETTLE",
                                                "ORDER_REFUND")
                                        .last("LIMIT 1 FOR UPDATE"))
                        .isEmpty(),
                "历史结算不可改用新协议");
        income = new MerchantOrderIncome();
        income.setOrderId(orderId);
        income.setMerchantId(merchantId);
        income.setRuleVersion(rule);
        income.setBaselineCents(baseline);
        income.setAdjustedCents(0L);
        income.setBaselineReceived(false);
        income.setCashCreditCents(0L);
        income.setFrozenCreditCents(0L);
        income.setDebtOffsetCents(0L);
        income.setCreateTime(now());
        income.setUpdateTime(now());
        require(incomes.insert(income) == 1, "收入锚点保存失败");
        return income;
    }

    private MerchantAccount lockAccount(Long merchantId) {
        accounts.ensureExists(merchantId);
        MerchantAccount account = accounts.selectByIdForUpdate(merchantId);
        require(account != null, "商家账户不存在");
        beginLedger(merchantId);
        return account;
    }

    public void beginLedger(Long merchantId) {
        if (fundLedger != null) fundLedger.opening(merchantId);
    }

    public void moneyLedger(Long merchantId, String key, String type, Long orderId) {
        if (fundLedger != null) fundLedger.record(merchantId, key, type, orderId);
    }

    private void requireSettlementV2() {
        if (settlementV2 == null) throw new BusinessException(503, "账期结算能力不可用");
    }

    private MerchantAfterSaleAccount sidecar(Long merchantId) {
        MerchantAfterSaleAccount sidecar =
                afterSaleAccounts.selectOne(
                        new LambdaQueryWrapper<MerchantAfterSaleAccount>()
                                .eq(MerchantAfterSaleAccount::getMerchantId, merchantId)
                                .last("FOR UPDATE"));
        if (sidecar == null) {
            sidecar = new MerchantAfterSaleAccount();
            sidecar.setMerchantId(merchantId);
            sidecar.setFrozenCents(0L);
            sidecar.setDebtCents(0L);
            sidecar.setUpdateTime(now());
            require(afterSaleAccounts.insert(sidecar) == 1, "售后账户保存失败");
        }
        return sidecar;
    }

    private void saveSidecar(MerchantAfterSaleAccount sidecar) {
        require(sidecar.getFrozenCents() >= 0 && sidecar.getDebtCents() >= 0, "售后余额异常");
        sidecar.setUpdateTime(now());
        require(afterSaleAccounts.updateById(sidecar) == 1, "售后账户更新失败");
    }

    private void changeAccount(MerchantAccount account, long available, long settled) {
        account.setAvailableBalance(account.getAvailableBalance().add(money(available)));
        account.setSettledAmount(account.getSettledAmount().add(money(settled)));
        require(account.getAvailableBalance().signum() >= 0, "商家可提现余额不足");
        require(
                accounts.update(
                                null,
                                new UpdateWrapper<MerchantAccount>()
                                        .eq("merchant_id", account.getMerchantId())
                                        .set("available_balance", account.getAvailableBalance())
                                        .set("settled_amount", account.getSettledAmount())
                                        .set("update_time", now()))
                        == 1,
                "商家账户更新失败");
    }

    private void ledger(
            Long merchantId,
            Long orderId,
            String type,
            long cash,
            MerchantAccount account,
            String kind,
            String request) {
        MerchantSettlementRecord row = new MerchantSettlementRecord();
        row.setMerchantId(merchantId);
        row.setBizType("ORDER");
        row.setBizId(orderId);
        row.setType(type);
        row.setAmount(money(cash));
        row.setBalanceAfter(account.getAvailableBalance());
        row.setRequestNo("MC_" + hash(List.of(kind, request)));
        row.setRemark("售后现金变化；应得调整和追偿见独立来源");
        row.setCreateTime(now());
        require(records.insert(row) == 1, "现金流水保存失败");
    }

    private void requireReady() {
        if (!ready) throw new BusinessException(503, "商家售后资金协议尚未迁移");
    }

    private static void identity(Long merchantId, Long orderId, String request, String rule) {
        require(
                merchantId != null && merchantId > 0 && orderId != null && orderId > 0,
                "订单或商家身份无效");
        require(request != null && request.matches("[A-Za-z0-9_-]{1,100}"), "资金动作请求号无效");
        require(RULE.equals(rule), "财务规则版本不支持");
    }

    private static void saleNo(String no) {
        require(no != null && no.matches("[A-Za-z0-9_-]{1,64}"), "售后号无效");
    }

    private static long cents(BigDecimal value) {
        require(
                value != null
                        && value.signum() >= 0
                        && value.compareTo(new BigDecimal("99999999.99")) <= 0,
                "资金金额无效");
        try {
            return value.movePointRight(2).longValueExact();
        } catch (ArithmeticException ex) {
            throw new BusinessException("金额精度须为分");
        }
    }

    private static BigDecimal money(long value) {
        return BigDecimal.valueOf(value, 2);
    }

    private static String hash(Object value) {
        try {
            return HexFormat.of()
                    .formatHex(
                            MessageDigest.getInstance("SHA-256")
                                    .digest(value.toString().getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static LocalDateTime now() {
        return LocalDateTime.now();
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new BusinessException(409, message);
    }
}
