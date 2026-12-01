package com.foodorder.merchant.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.foodorder.common.exception.BusinessException;
import com.foodorder.common.result.OutcomeStatus;
import com.foodorder.common.settlement.SettlementRule;
import com.foodorder.merchant.client.OrderInternalClient;
import com.foodorder.merchant.dto.SettlementAdjustmentDTO;
import com.foodorder.merchant.dto.SettlementBaselineDTO;
import com.foodorder.merchant.dto.SettlementHoldDTO;
import com.foodorder.merchant.entity.MerchantAccount;
import com.foodorder.merchant.entity.MerchantAfterSaleAccount;
import com.foodorder.merchant.entity.MerchantOrderIncome;
import com.foodorder.merchant.entity.MerchantReceivable;
import com.foodorder.merchant.entity.MerchantSettlementAdjustment;
import com.foodorder.merchant.entity.MerchantSettlementHold;
import com.foodorder.merchant.entity.MerchantSettlementHoldSource;
import com.foodorder.merchant.entity.MerchantSettlementItem;
import com.foodorder.merchant.entity.MerchantSettlementRecord;
import com.foodorder.merchant.mapper.MerchantAccountMapper;
import com.foodorder.merchant.mapper.MerchantAfterSaleAccountMapper;
import com.foodorder.merchant.mapper.MerchantOrderIncomeMapper;
import com.foodorder.merchant.mapper.MerchantReceivableMapper;
import com.foodorder.merchant.mapper.MerchantSettlementAdjustmentMapper;
import com.foodorder.merchant.mapper.MerchantSettlementHoldMapper;
import com.foodorder.merchant.mapper.MerchantSettlementHoldSourceMapper;
import com.foodorder.merchant.mapper.MerchantSettlementItemMapper;
import com.foodorder.merchant.mapper.MerchantSettlementRecordMapper;
import com.foodorder.merchant.vo.SettlementAdjustmentVO;
import com.foodorder.merchant.vo.SettlementHoldVO;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** Frozen D rules survive closing the creation flag. No remote call occurs under a funds lock. */
@Service
@lombok.extern.slf4j.Slf4j
public class MerchantSettlementV2FundsService {
    private final MerchantAccountMapper accounts;
    private final MerchantAfterSaleAccountMapper sidecars;
    private final MerchantOrderIncomeMapper incomes;
    private final MerchantSettlementItemMapper items;
    private final MerchantSettlementHoldMapper holds;
    private final MerchantSettlementHoldSourceMapper sources;
    private final MerchantSettlementAdjustmentMapper adjustments;
    private final MerchantReceivableMapper receivables;
    private final MerchantSettlementRecordMapper records;
    private final MerchantFundLedgerService ledger;
    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;
    private final OrderInternalClient orders;

    public MerchantSettlementV2FundsService(
            MerchantAccountMapper accounts,
            MerchantAfterSaleAccountMapper sidecars,
            MerchantOrderIncomeMapper incomes,
            MerchantSettlementItemMapper items,
            MerchantSettlementHoldMapper holds,
            MerchantSettlementHoldSourceMapper sources,
            MerchantSettlementAdjustmentMapper adjustments,
            MerchantReceivableMapper receivables,
            MerchantSettlementRecordMapper records,
            MerchantFundLedgerService ledger,
            JdbcTemplate jdbc,
            PlatformTransactionManager manager,
            OrderInternalClient orders) {
        this.orders = orders;
        this.accounts = accounts;
        this.sidecars = sidecars;
        this.incomes = incomes;
        this.items = items;
        this.holds = holds;
        this.sources = sources;
        this.adjustments = adjustments;
        this.receivables = receivables;
        this.records = records;
        this.ledger = ledger;
        this.jdbc = jdbc;
        tx = new TransactionTemplate(manager);
        tx.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
    }

    public void baseline(SettlementBaselineDTO command) {
        identity(
                command.merchantId(),
                command.orderId(),
                command.requestNo(),
                command.ruleVersion());
        long paid = cents(command.userPaid()),
                subsidy = cents(command.platformSubsidy()),
                gross = Math.addExact(paid, subsidy);
        long goods = cents(command.goodsAmount()),
                discount = cents(command.merchantDiscount()),
                pack = cents(command.packagingFee()),
                delivery = cents(command.deliveryFee());
        require(
                discount <= goods
                        && subsidy <= goods - discount
                        && goods - discount + pack + delivery == gross,
                "结算费用分项与实付、补贴不一致");
        var rule = SettlementRule.parse(command.ruleVersion());
        require(!rule.goodsOnly() || rule.goodsBaseCents() == goods - discount, "原商品计佣基数与费用不一致");
        require(command.completedAt() != null, "缺少原完成时间");
        LocalDateTime completedAt;
        try {
            completedAt =
                    LocalDateTime.ofInstant(Instant.parse(command.completedAt()), ZoneOffset.UTC);
        } catch (java.time.format.DateTimeParseException ex) {
            throw new BusinessException(409, "原完成时间必须是带偏移的 UTC 时间");
        }
        String digest =
                MerchantFundLedgerService.key(
                                List.of(
                                                command.merchantId(),
                                                command.orderId(),
                                                command.requestNo(),
                                                command.ruleVersion(),
                                                paid,
                                                subsidy,
                                                goods,
                                                discount,
                                                pack,
                                                delivery,
                                                completedAt)
                                        .toString())
                        .substring(2);
        tx.executeWithoutResult(
                status -> {
                    MerchantAccount account = lock(command.merchantId());
                    MerchantOrderIncome income =
                            income(
                                    command.merchantId(),
                                    command.orderId(),
                                    command.ruleVersion(),
                                    gross);
                    MerchantSettlementItem item = item(income);
                    MerchantAfterSaleAccount sidecar = sidecar(command.merchantId());
                    if (Boolean.TRUE.equals(income.getBaselineReceived())) {
                        require(digest.equals(income.getBaselineDigest()), "结算基准请求变参");
                        return;
                    }
                    LocalDateTime dbNow = now();
                    require(!completedAt.isAfter(dbNow.plusSeconds(1)), "完成时间晚于数据库时间");
                    item.setGoodsCents(goods);
                    item.setMerchantDiscountCents(discount);
                    item.setPlatformDiscountCents(subsidy);
                    item.setPackagingCents(pack);
                    item.setDeliveryCents(delivery);
                    item.setDueAt(
                            completedAt.plusSeconds(
                                    SettlementRule.parse(item.getRuleVersion()).waitSeconds()));
                    long remaining = gross - item.getCommissionCents() - item.getNetAdjustedCents(),
                            frozen = 0;
                    for (var hold : holds.lockOrder(command.orderId())) {
                        if (!"PENDING_BASELINE".equals(hold.getStatus())) continue;
                        long reserve = Math.min(hold.getRiskCents(), remaining - frozen);
                        hold.setFrozenCents(reserve);
                        hold.setStatus("FROZEN");
                        hold.setUpdateTime(dbNow);
                        require(holds.updateById(hold) == 1, "冻结更新失败");
                        var source = source(hold.getHoldNo());
                        source.setPendingCents(reserve);
                        require(sources.updateById(source) == 1, "冻结来源保存失败");
                        frozen += reserve;
                    }
                    item.setPendingCents(remaining - frozen);
                    save(item);
                    sidecar.setFrozenCents(sidecar.getFrozenCents() + frozen);
                    save(sidecar);
                    change(account, 0, remaining);
                    income.setBaselineReceived(true);
                    income.setBaselineRequestNo(command.requestNo());
                    income.setBaselineDigest(digest);
                    income.setFrozenCreditCents(frozen);
                    income.setUpdateTime(dbNow);
                    require(incomes.updateById(income) == 1, "收入保存失败");
                    cashRecord(
                            command.merchantId(),
                            command.orderId(),
                            "D_BASELINE",
                            0,
                            command.requestNo());
                    ledger.record(
                            command.merchantId(),
                            "BASELINE:" + command.requestNo(),
                            "D_BASELINE",
                            command.orderId());
                });
    }

    public SettlementHoldVO hold(SettlementHoldDTO command, boolean release) {
        identity(
                command.merchantId(),
                command.orderId(),
                command.requestNo(),
                command.ruleVersion());
        saleNo(command.afterSaleNo());
        long gross = cents(command.baseline()), risk = cents(command.amount());
        require(risk <= gross, "冻结风险超过原收入");
        return tx.execute(
                status -> {
                    MerchantAccount account = lock(command.merchantId());
                    var income =
                            income(
                                    command.merchantId(),
                                    command.orderId(),
                                    command.ruleVersion(),
                                    gross);
                    var item = item(income);
                    var sidecar = sidecar(command.merchantId());
                    var ordered = holds.lockOrder(command.orderId());
                    var hold =
                            ordered.stream()
                                    .filter(h -> h.getHoldNo().equals(command.afterSaleNo()))
                                    .findFirst()
                                    .orElse(null);
                    if (hold != null) {
                        require(
                                hold.getMerchantId().equals(command.merchantId())
                                        && hold.getRiskCents() == risk,
                                "冻结号已绑定其他方案");
                        String request =
                                release ? hold.getReleaseRequestNo() : hold.getFreezeRequestNo();
                        require(
                                request == null || request.equals(command.requestNo()),
                                "冻结动作请求号已变化");
                        if (request != null) return MerchantAfterSaleVoMapper.INSTANCE.hold(hold);
                    } else {
                        require(holds.selectById(command.afterSaleNo()) == null, "冻结号已绑定其他订单");
                        hold = new MerchantSettlementHold();
                        hold.setHoldNo(command.afterSaleNo());
                        hold.setOrderId(command.orderId());
                        hold.setMerchantId(command.merchantId());
                        hold.setRiskCents(risk);
                        hold.setFrozenCents(0L);
                        hold.setCreateTime(now());
                    }
                    var source = source(command.afterSaleNo());
                    if (release) {
                        hold.setReleaseRequestNo(command.requestNo());
                        if (!"CONSUMED".equals(hold.getStatus())) {
                            item.setPendingCents(item.getPendingCents() + source.getPendingCents());
                            long available = source.getAvailableCents();
                            long offset =
                                    offset(sidecar, available, "RELEASE:" + command.requestNo());
                            offset +=
                                    ledger.reserve(
                                            command.merchantId(),
                                            "RELEASE:" + command.requestNo(),
                                            available - offset,
                                            sidecar.getDebtCents());
                            change(account, available - offset, 0);
                            sidecar.setFrozenCents(
                                    sidecar.getFrozenCents() - hold.getFrozenCents());
                            clear(source);
                            hold.setFrozenCents(0L);
                            hold.setStatus("RELEASED");
                        }
                    } else {
                        hold.setFreezeRequestNo(command.requestNo());
                        if (!terminal(hold)) {
                            long active =
                                    ordered.stream()
                                            .filter(h -> !terminal(h))
                                            .mapToLong(MerchantSettlementHold::getRiskCents)
                                            .sum();
                            require(
                                    income.getAdjustedCents() + active + risk <= gross,
                                    "累计售后风险超过原收入");
                            if (!Boolean.TRUE.equals(income.getBaselineReceived()))
                                hold.setStatus("PENDING_BASELINE");
                            else {
                                long capacity =
                                        gross
                                                - item.getCommissionCents()
                                                - item.getNetAdjustedCents()
                                                - ordered.stream()
                                                        .mapToLong(
                                                                MerchantSettlementHold
                                                                        ::getFrozenCents)
                                                        .sum();
                                long reserve = Math.min(risk, Math.max(0, capacity)),
                                        pending = Math.min(item.getPendingCents(), reserve);
                                long available =
                                        Math.min(
                                                cents(account.getAvailableBalance()),
                                                reserve - pending);
                                item.setPendingCents(item.getPendingCents() - pending);
                                source.setPendingCents(pending);
                                source.setAvailableCents(available);
                                hold.setFrozenCents(pending + available);
                                hold.setStatus(
                                        pending + available == reserve ? "FROZEN" : "SHORTFALL");
                                sidecar.setFrozenCents(
                                        sidecar.getFrozenCents() + pending + available);
                                change(account, -available, 0);
                            }
                        }
                    }
                    save(item);
                    save(sidecar);
                    require(sources.updateById(source) == 1, "冻结来源保存失败");
                    hold.setUpdateTime(now());
                    require(
                            ordered.stream()
                                            .anyMatch(
                                                    h ->
                                                            h.getHoldNo()
                                                                    .equals(command.afterSaleNo()))
                                    ? holds.updateById(hold) == 1
                                    : holds.insert(hold) == 1,
                            "冻结事实保存失败");
                    ledger.record(
                            command.merchantId(),
                            (release ? "RELEASE:" : "FREEZE:") + command.requestNo(),
                            release ? "D_HOLD_RELEASE" : "D_HOLD_FREEZE",
                            command.orderId());
                    return MerchantAfterSaleVoMapper.INSTANCE.hold(hold);
                });
    }

    public SettlementAdjustmentVO adjust(SettlementAdjustmentDTO command) {
        identity(
                command.merchantId(),
                command.orderId(),
                command.requestNo(),
                command.ruleVersion());
        saleNo(command.afterSaleNo());
        long gross = cents(command.baseline()),
                user = cents(command.userRefund()),
                subsidy = cents(command.platformSubsidyWithdrawal()),
                amount = Math.addExact(user, subsidy);
        var rule = SettlementRule.parse(command.ruleVersion());
        long goodsRefund = rule.goodsOnly() ? cents(command.goodsRefundBase()) : 0;
        require(goodsRefund <= amount, "商品退佣基数超过调整额");
        String original =
                List.of(
                                command.merchantId(),
                                command.orderId(),
                                command.afterSaleNo(),
                                command.requestNo(),
                                command.ruleVersion(),
                                gross,
                                user,
                                subsidy)
                        .toString();
        String digest =
                MerchantFundLedgerService.key(
                                original + (rule.goodsOnly() ? ":" + goodsRefund : ""))
                        .substring(2);
        return tx.execute(
                status -> {
                    MerchantAccount account = lock(command.merchantId());
                    var income =
                            income(
                                    command.merchantId(),
                                    command.orderId(),
                                    command.ruleVersion(),
                                    gross);
                    var item = item(income);
                    var sidecar = sidecar(command.merchantId());
                    var hold =
                            holds.lockOrder(command.orderId()).stream()
                                    .filter(h -> h.getHoldNo().equals(command.afterSaleNo()))
                                    .findFirst()
                                    .orElse(null);
                    var previous =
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
                            hold != null && hold.getRiskCents() == amount && !terminal(hold),
                            "对应冻结事实未确认或已释放");
                    var source = source(command.afterSaleNo());
                    require(income.getAdjustedCents() + amount <= gross, "累计调整超过原收入");
                    long net;
                    if (rule.goodsOnly()) {
                        long previousBase =
                                jdbc.queryForObject(
                                        "SELECT refunded_cents FROM merchant_settlement_goods_basis WHERE order_id=? FOR UPDATE",
                                        Long.class,
                                        command.orderId());
                        net = rule.goodsNetAdjustment(gross, previousBase, goodsRefund, amount);
                        require(
                                jdbc.update(
                                                "UPDATE merchant_settlement_goods_basis SET refunded_cents=refunded_cents+? WHERE order_id=?",
                                                goodsRefund,
                                                command.orderId())
                                        == 1,
                                "商品退佣累计保存失败");
                    } else net = rule.netAdjustment(gross, income.getAdjustedCents(), amount);
                    boolean before = !Boolean.TRUE.equals(income.getBaselineReceived());
                    long consumed = 0, cash = 0, debt = 0;
                    if (!before) {
                        long pendingUsed = Math.min(source.getPendingCents(), net),
                                availableUsed =
                                        Math.min(source.getAvailableCents(), net - pendingUsed);
                        consumed = pendingUsed + availableUsed;
                        item.setPendingCents(
                                item.getPendingCents() + source.getPendingCents() - pendingUsed);
                        long returned = source.getAvailableCents() - availableUsed;
                        cash = Math.min(cents(account.getAvailableBalance()), net - consumed);
                        debt = net - consumed - cash;
                        change(account, -cash, -net);
                        sidecar.setFrozenCents(sidecar.getFrozenCents() - hold.getFrozenCents());
                        sidecar.setDebtCents(sidecar.getDebtCents() + debt);
                        long offset = offset(sidecar, returned, "ADJUST:" + command.requestNo());
                        offset +=
                                ledger.reserve(
                                        command.merchantId(),
                                        "ADJUST:" + command.requestNo(),
                                        returned - offset,
                                        sidecar.getDebtCents());
                        change(account, returned - offset, 0);
                    }
                    clear(source);
                    require(sources.updateById(source) == 1, "冻结来源消费失败");
                    hold.setFrozenCents(0L);
                    hold.setStatus("CONSUMED");
                    hold.setUpdateTime(now());
                    require(holds.updateById(hold) == 1, "冻结消费失败");
                    income.setAdjustedCents(income.getAdjustedCents() + amount);
                    income.setUpdateTime(now());
                    require(incomes.updateById(income) == 1, "累计调整保存失败");
                    item.setNetAdjustedCents(item.getNetAdjustedCents() + net);
                    save(item);
                    save(sidecar);
                    var row = new MerchantSettlementAdjustment();
                    row.setMerchantId(command.merchantId());
                    row.setOrderId(command.orderId());
                    row.setAfterSaleNo(command.afterSaleNo());
                    row.setRequestNo(command.requestNo());
                    row.setRequestDigest(digest);
                    row.setUserRefundCents(user);
                    row.setSubsidyWithdrawalCents(subsidy);
                    row.setAdjustmentCents(amount);
                    row.setAvailableDebitCents(cash);
                    row.setFrozenConsumedCents(consumed);
                    row.setDebtAddedCents(debt);
                    row.setBeforeBaseline(before);
                    row.setCreateTime(now());
                    require(adjustments.insert(row) == 1, "调整来源保存失败");
                    jdbc.update(
                            "INSERT INTO merchant_settlement_net_adjustment (adjustment_id,net_cents,commission_reversal_cents) VALUES (?,?,?)",
                            row.getId(),
                            net,
                            amount - net);
                    if (debt > 0) {
                        var receivable = new MerchantReceivable();
                        receivable.setAdjustmentId(row.getId());
                        receivable.setMerchantId(command.merchantId());
                        receivable.setOriginalCents(debt);
                        receivable.setRemainingCents(debt);
                        receivable.setCreateTime(now());
                        receivable.setUpdateTime(now());
                        require(receivables.insert(receivable) == 1, "追偿来源保存失败");
                    }
                    cashRecord(
                            command.merchantId(),
                            command.orderId(),
                            "D_ADJUSTMENT",
                            -cash,
                            command.requestNo());
                    ledger.record(
                            command.merchantId(),
                            "ADJUST:" + command.requestNo(),
                            "D_ADJUSTMENT",
                            command.orderId());
                    return MerchantAfterSaleVoMapper.INSTANCE.adjustment(row);
                });
    }

    /** 先按行领取查询窗口；未授权订单暂缓重查，不能长期占满有界扫描。 */
    public int releaseDue(int limit) {
        if (!ledger.ready()) return 0;
        require(limit > 0 && limit <= 500, "释放批次无效");
        var due =
                jdbc.queryForList(
                        """
                SELECT order_id,merchant_id FROM merchant_settlement_item i
                WHERE released=0 AND due_at<=UTC_TIMESTAMP(6) AND NOT EXISTS
                (SELECT 1 FROM merchant_settlement_hold h WHERE h.order_id=i.order_id AND h.status NOT IN ('RELEASED','CONSUMED'))
                AND NOT EXISTS (SELECT 1 FROM merchant_settlement_release_check c
                    WHERE c.order_id=i.order_id AND c.next_check_at>UTC_TIMESTAMP(6))
                ORDER BY due_at,order_id LIMIT ?
                """,
                        limit);
        int count = 0;
        for (var row : due) {
            try {
                long orderId = ((Number) row.get("order_id")).longValue();
                if (claimReleaseCheck(orderId)
                        && releaseOrder(((Number) row.get("merchant_id")).longValue(), orderId))
                    count++;
            } catch (RuntimeException error) {
                log.error("到期待结算释放失败，保留原事实等待重试，orderId={}", row.get("order_id"), error);
            }
        }
        return count;
    }

    private boolean claimReleaseCheck(long orderId) {
        jdbc.update(
                "INSERT IGNORE INTO merchant_settlement_release_check(order_id,next_check_at) VALUES (?,UTC_TIMESTAMP(6))",
                orderId);
        return jdbc.update(
                        """
                UPDATE merchant_settlement_release_check SET next_check_at=TIMESTAMPADD(SECOND,60,UTC_TIMESTAMP(6))
                WHERE order_id=? AND next_check_at<=UTC_TIMESTAMP(6)
                """,
                        orderId)
                == 1;
    }

    public boolean releaseOrder(Long merchantId, Long orderId) {
        if (!ledger.ready()) return false;
        var candidate =
                items.selectOne(
                        new LambdaQueryWrapper<MerchantSettlementItem>()
                                .eq(MerchantSettlementItem::getOrderId, orderId));
        if (candidate == null
                || Boolean.TRUE.equals(candidate.getReleased())
                || candidate.getDueAt() == null
                || candidate.getDueAt().isAfter(now())) return false;
        require(Objects.equals(candidate.getMerchantId(), merchantId), "结算明细归属无效");
        // 不能持资金锁调用订单；远端先永久封存新增售后，再在本地锁内复核到期和冻结事实。
        var authorization =
                orders.authorizeSettlementRelease(orderId, merchantId, candidate.getRuleVersion());
        if (authorization == null
                || authorization.getCode() == 200
                        && (authorization.getData() == null
                                || authorization.getOutcome() != null
                                        && authorization.getOutcome() != OutcomeStatus.SUCCESS))
            throw new BusinessException(503, "订单结算释放授权未确认", OutcomeStatus.UNKNOWN);
        if (authorization.getCode() != 200)
            throw BusinessException.fromResult(authorization, "订单结算释放授权未确认");
        if (!Boolean.TRUE.equals(authorization.getData())) return false;
        return Boolean.TRUE.equals(
                tx.execute(
                        status -> {
                            var account = lock(merchantId);
                            var income =
                                    incomes.selectOne(
                                            new LambdaQueryWrapper<MerchantOrderIncome>()
                                                    .eq(MerchantOrderIncome::getOrderId, orderId)
                                                    .last("FOR UPDATE"));
                            require(
                                    income != null && income.getMerchantId().equals(merchantId),
                                    "结算明细归属无效");
                            var item = item(income);
                            var sidecar = sidecar(merchantId);
                            if (Boolean.TRUE.equals(item.getReleased())
                                    || item.getDueAt() == null
                                    || item.getDueAt().isAfter(now())
                                    || holds.lockOrder(orderId).stream()
                                            .anyMatch(h -> !terminal(h))) return false;
                            long pending = item.getPendingCents();
                            String key = "DUE:" + orderId + ":" + item.getRowVersion();
                            long offset = offset(sidecar, pending, key),
                                    cash = sidecar.getDebtCents() > 0 ? 0 : pending - offset;
                            if (pending > 0 && offset == 0 && cash == 0) return false;
                            item.setPendingCents(pending - offset - cash);
                            item.setReleased(item.getPendingCents() == 0);
                            save(item);
                            save(sidecar);
                            change(account, cash, 0);
                            ledger.record(merchantId, key, "D_RELEASE", orderId);
                            cashRecord(merchantId, orderId, "D_RELEASE", cash, key);
                            return true;
                        }));
    }

    public void releaseReservedCredits(int limit) {
        if (!ledger.ready()) return;
        require(limit > 0 && limit <= 500, "追偿缓冲批次无效");
        for (var due :
                jdbc.queryForList(
                        "SELECT id,merchant_id FROM merchant_credit_reserve WHERE pending_cents>0 ORDER BY id LIMIT ?",
                        limit)) {
            try {
                releaseReservedCredit(due);
            } catch (RuntimeException error) {
                log.error("追偿缓冲释放失败，保留原事实等待重试，reserveId={}", due.get("id"), error);
            }
        }
    }

    private void releaseReservedCredit(Map<String, Object> due) {
        tx.executeWithoutResult(
                status -> {
                    long id = ((Number) due.get("id")).longValue(),
                            merchantId = ((Number) due.get("merchant_id")).longValue();
                    var account = lock(merchantId);
                    var row =
                            jdbc.queryForMap(
                                    "SELECT * FROM merchant_credit_reserve WHERE id=? FOR UPDATE",
                                    id);
                    long pending = ((Number) row.get("pending_cents")).longValue();
                    if (pending == 0) return;
                    var sidecar = sidecar(merchantId);
                    String key = "RESERVE_RELEASE:" + id + ":" + row.get("row_version");
                    long offset = offset(sidecar, pending, key),
                            cash = sidecar.getDebtCents() > 0 ? 0 : pending - offset;
                    if (offset == 0 && cash == 0) return;
                    require(
                            jdbc.update(
                                            "UPDATE merchant_credit_reserve SET pending_cents=?,row_version=row_version+1 WHERE id=?",
                                            pending - offset - cash,
                                            id)
                                    == 1,
                            "追偿缓冲更新失败");
                    save(sidecar);
                    change(account, cash, 0);
                    Long origin =
                            jdbc.queryForObject(
                                    "SELECT MIN(id) FROM merchant_fund_ledger WHERE merchant_id=? AND event_key=?",
                                    Long.class,
                                    merchantId,
                                    row.get("credit_key"));
                    ledger.record(merchantId, key, "D_RESERVE_RELEASE", null, origin);
                });
    }

    private MerchantAccount lock(Long merchantId) {
        require(ledger.ready(), "账期结算协议尚未迁移");
        accounts.ensureExists(merchantId);
        var account = accounts.selectByIdForUpdate(merchantId);
        ledger.opening(merchantId);
        return account;
    }

    private MerchantOrderIncome income(Long merchantId, Long orderId, String rule, long gross) {
        var row =
                incomes.selectOne(
                        new LambdaQueryWrapper<MerchantOrderIncome>()
                                .eq(MerchantOrderIncome::getOrderId, orderId)
                                .last("FOR UPDATE"));
        if (row != null) {
            require(
                    row.getMerchantId().equals(merchantId)
                            && row.getRuleVersion().equals(rule)
                            && row.getBaselineCents() == gross,
                    "订单收入身份或基准已变化");
            return row;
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
        row = new MerchantOrderIncome();
        row.setOrderId(orderId);
        row.setMerchantId(merchantId);
        row.setRuleVersion(rule);
        row.setBaselineCents(gross);
        row.setAdjustedCents(0L);
        row.setBaselineReceived(false);
        row.setCashCreditCents(0L);
        row.setFrozenCreditCents(0L);
        row.setDebtOffsetCents(0L);
        row.setCreateTime(now());
        row.setUpdateTime(now());
        require(incomes.insert(row) == 1, "收入锚点保存失败");
        return row;
    }

    private MerchantSettlementItem item(MerchantOrderIncome income) {
        var row =
                items.selectOne(
                        new LambdaQueryWrapper<MerchantSettlementItem>()
                                .eq(MerchantSettlementItem::getOrderId, income.getOrderId())
                                .last("FOR UPDATE"));
        if (row != null) return row;
        var rule = SettlementRule.parse(income.getRuleVersion());
        if (rule.goodsOnly()) require(ledger.goodsReady(), "商品计佣协议尚未迁移");
        row = new MerchantSettlementItem();
        row.setOrderId(income.getOrderId());
        row.setMerchantId(income.getMerchantId());
        row.setRuleVersion(income.getRuleVersion());
        row.setGrossCents(income.getBaselineCents());
        row.setCommissionCents(
                SettlementRule.parse(row.getRuleVersion()).commission(row.getGrossCents()));
        row.setNetAdjustedCents(0L);
        row.setPendingCents(0L);
        row.setReleased(false);
        row.setRowVersion(0L);
        row.setCreateTime(now());
        row.setUpdateTime(now());
        require(items.insert(row) == 1, "结算明细保存失败");
        if (rule.goodsOnly())
            require(
                    jdbc.update(
                                    "INSERT INTO merchant_settlement_goods_basis (order_id,original_cents,refunded_cents) VALUES (?,?,0)",
                                    income.getOrderId(),
                                    rule.goodsBaseCents())
                            == 1,
                    "原商品退佣基数保存失败");
        return row;
    }

    private MerchantAfterSaleAccount sidecar(Long merchantId) {
        var row =
                sidecars.selectOne(
                        new LambdaQueryWrapper<MerchantAfterSaleAccount>()
                                .eq(MerchantAfterSaleAccount::getMerchantId, merchantId)
                                .last("FOR UPDATE"));
        if (row == null) {
            row = new MerchantAfterSaleAccount();
            row.setMerchantId(merchantId);
            row.setFrozenCents(0L);
            row.setDebtCents(0L);
            row.setUpdateTime(now());
            require(sidecars.insert(row) == 1, "售后账户保存失败");
        }
        return row;
    }

    private MerchantSettlementHoldSource source(String no) {
        var row =
                sources.selectOne(
                        new LambdaQueryWrapper<MerchantSettlementHoldSource>()
                                .eq(MerchantSettlementHoldSource::getHoldNo, no)
                                .last("FOR UPDATE"));
        if (row == null) {
            row = new MerchantSettlementHoldSource();
            row.setHoldNo(no);
            row.setPendingCents(0L);
            row.setAvailableCents(0L);
            require(sources.insert(row) == 1, "冻结来源保存失败");
        }
        return row;
    }

    private long offset(MerchantAfterSaleAccount sidecar, long credit, String key) {
        long remaining = Math.min(credit, sidecar.getDebtCents()), offset = remaining;
        for (var source :
                remaining == 0
                        ? List.<MerchantReceivable>of()
                        : receivables.lockOutstanding(sidecar.getMerchantId())) {
            long applied = Math.min(remaining, source.getRemainingCents());
            source.setRemainingCents(source.getRemainingCents() - applied);
            source.setUpdateTime(now());
            require(receivables.updateById(source) == 1, "追偿抵扣失败");
            ledger.offset(sidecar.getMerchantId(), source.getId(), key, applied);
            remaining -= applied;
            if (remaining == 0) break;
        }
        offset -= remaining;
        sidecar.setDebtCents(sidecar.getDebtCents() - offset);
        return offset;
    }

    private void change(MerchantAccount account, long available, long earned) {
        account.setAvailableBalance(
                account.getAvailableBalance().add(BigDecimal.valueOf(available, 2)));
        account.setSettledAmount(account.getSettledAmount().add(BigDecimal.valueOf(earned, 2)));
        require(account.getAvailableBalance().signum() >= 0, "可提现余额不足");
        require(
                accounts.update(
                                null,
                                new UpdateWrapper<MerchantAccount>()
                                        .eq("merchant_id", account.getMerchantId())
                                        .set("available_balance", account.getAvailableBalance())
                                        .set("settled_amount", account.getSettledAmount())
                                        .set("update_time", now()))
                        == 1,
                "账户更新失败");
    }

    private void save(MerchantSettlementItem row) {
        row.setRowVersion(row.getRowVersion() + 1);
        row.setUpdateTime(now());
        require(items.updateById(row) == 1, "待结算保存失败");
    }

    private void save(MerchantAfterSaleAccount row) {
        require(row.getFrozenCents() >= 0 && row.getDebtCents() >= 0, "资金来源异常");
        row.setUpdateTime(now());
        require(sidecars.updateById(row) == 1, "资金来源保存失败");
    }

    private void cashRecord(Long merchantId, Long orderId, String type, long cash, String request) {
        var row = new MerchantSettlementRecord();
        row.setMerchantId(merchantId);
        row.setBizType("ORDER");
        row.setBizId(orderId);
        row.setType(type);
        row.setAmount(BigDecimal.valueOf(cash, 2));
        row.setBalanceAfter(accounts.selectById(merchantId).getAvailableBalance());
        row.setRequestNo(MerchantFundLedgerService.key(type + ":" + request));
        row.setRemark("账期现金变化；分池和应得详见资金账本");
        row.setCreateTime(now());
        require(records.insert(row) == 1, "现金流水保存失败");
    }

    private LocalDateTime now() {
        return jdbc.queryForObject("SELECT UTC_TIMESTAMP(6)", LocalDateTime.class);
    }

    private static void clear(MerchantSettlementHoldSource source) {
        source.setPendingCents(0L);
        source.setAvailableCents(0L);
    }

    private static boolean terminal(MerchantSettlementHold hold) {
        return Set.of("RELEASED", "CONSUMED").contains(Objects.toString(hold.getStatus(), ""));
    }

    private static void identity(Long merchantId, Long orderId, String request, String rule) {
        require(
                merchantId != null && merchantId > 0 && orderId != null && orderId > 0,
                "订单或商家身份无效");
        require(request != null && request.matches("[A-Za-z0-9_-]{1,100}"), "资金请求号无效");
        SettlementRule.parse(rule);
    }

    private static void saleNo(String no) {
        require(no != null && no.matches("[A-Za-z0-9_-]{1,64}"), "售后号无效");
    }

    private static long cents(BigDecimal value) {
        require(
                value != null
                        && value.signum() >= 0
                        && value.compareTo(new BigDecimal("99999999.99")) <= 0,
                "金额无效");
        try {
            return value.movePointRight(2).longValueExact();
        } catch (ArithmeticException ex) {
            throw new BusinessException(409, "金额精度须为分");
        }
    }

    private static void require(boolean value, String message) {
        if (!value) throw new BusinessException(409, message);
    }
}
