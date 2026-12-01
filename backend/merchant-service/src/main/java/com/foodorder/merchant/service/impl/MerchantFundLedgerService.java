package com.foodorder.merchant.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.foodorder.common.exception.BusinessException;
import com.foodorder.merchant.config.MerchantSettlementCapabilities;
import com.foodorder.merchant.config.MerchantWithdrawalOperationsCapabilities;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Collections;
import java.util.HexFormat;
import java.util.List;

/** Caller holds merchant_account first. Entries and checkpoints share the money transaction. */
@Service
public class MerchantFundLedgerService {
    public record Balances(
            long pending,
            long available,
            long afterSale,
            long withdrawHold,
            long debt,
            long withdrawn,
            long earned) {}

    private final JdbcTemplate jdbc;
    private final ObjectMapper json = new ObjectMapper();
    private final boolean ready;
    private final boolean goodsReady;
    private final MerchantWithdrawalOperationsCapabilities withdrawalOperations;

    /** 保留原构造器给既有测试和直接调用方：不关联提现运营能力。 */
    public MerchantFundLedgerService(
            JdbcTemplate jdbc, MerchantSettlementCapabilities capabilities) {
        this(jdbc, capabilities, null);
    }

    @Autowired
    public MerchantFundLedgerService(
            JdbcTemplate jdbc,
            MerchantSettlementCapabilities capabilities,
            MerchantWithdrawalOperationsCapabilities withdrawalOperations) {
        this.jdbc = jdbc;
        ready = capabilities.ready();
        goodsReady = capabilities.goodsReady();
        this.withdrawalOperations = withdrawalOperations;
    }

    public boolean ready() {
        return ready;
    }

    public boolean goodsReady() {
        return goodsReady;
    }

    public void enrichAssistant(
            com.foodorder.merchant.vo.MerchantAssistantSettlementSummaryVO view,
            List<Long> merchantIds,
            java.time.LocalDateTime periodStart) {
        if (!ready || merchantIds.isEmpty()) return;
        if (merchantIds.size() > 100)
            throw new IllegalArgumentException("Settlement query batch too large");
        String ids = String.join(",", Collections.nCopies(merchantIds.size(), "?"));
        long[] pools =
                jdbc.query(
                        connection -> {
                            var statement =
                                    connection.prepareStatement(
                                            "SELECT COALESCE(SUM((SELECT COALESCE(SUM(pending_cents),0) FROM merchant_settlement_item i WHERE i.merchant_id=a.merchant_id)+(SELECT COALESCE(SUM(pending_cents),0) FROM merchant_credit_reserve r WHERE r.merchant_id=a.merchant_id)),0),COALESCE(SUM(s.frozen_cents),0),COALESCE(SUM(s.debt_cents),0) FROM merchant_account a LEFT JOIN merchant_after_sale_account s ON s.merchant_id=a.merchant_id WHERE a.merchant_id IN ("
                                                    + ids
                                                    + ")");
                            statement.setQueryTimeout(2);
                            for (int i = 0; i < merchantIds.size(); i++)
                                statement.setLong(i + 1, merchantIds.get(i));
                            return statement;
                        },
                        rs -> {
                            rs.next();
                            return new long[] {rs.getLong(1), rs.getLong(2), rs.getLong(3)};
                        });
        view.setPendingSettlementBalance(
                view.getPendingSettlementBalance().add(java.math.BigDecimal.valueOf(pools[0], 2)));
        view.setAfterSaleFrozenAmount(
                view.getAfterSaleFrozenAmount().add(java.math.BigDecimal.valueOf(pools[1], 2)));
        view.setReceivableAmount(
                view.getReceivableAmount().add(java.math.BigDecimal.valueOf(pools[2], 2)));
        var utc =
                periodStart
                        .atZone(MerchantStatementService.ZONE)
                        .withZoneSameInstant(java.time.ZoneOffset.UTC)
                        .toLocalDateTime();
        long[] amounts = periodAmounts(merchantIds, utc, periodStart);
        view.setPeriodSettlementAmount(
                view.getPeriodSettlementAmount().add(java.math.BigDecimal.valueOf(amounts[0], 2)));
        view.setPeriodRefundAmount(
                view.getPeriodRefundAmount().add(java.math.BigDecimal.valueOf(amounts[1], 2)));
    }

    public void enrich(com.foodorder.merchant.vo.MerchantAccountVO view) {
        if (ready)
            view.setPendingSettlementBalance(
                    java.math.BigDecimal.valueOf(
                            jdbc.queryForObject(
                                    "SELECT (SELECT COALESCE(SUM(pending_cents),0) FROM merchant_settlement_item WHERE merchant_id=?)+(SELECT COALESCE(SUM(pending_cents),0) FROM merchant_credit_reserve WHERE merchant_id=?)",
                                    Long.class,
                                    view.getMerchantId(),
                                    view.getMerchantId()),
                            2));
    }

    public void enrich(com.foodorder.merchant.vo.AdminSettlementSummaryVO view) {
        if (!ready) return;
        view.setTotalPendingSettlementBalance(
                java.math.BigDecimal.valueOf(
                        jdbc.queryForObject(
                                "SELECT (SELECT COALESCE(SUM(pending_cents),0) FROM merchant_settlement_item)+(SELECT COALESCE(SUM(pending_cents),0) FROM merchant_credit_reserve)",
                                Long.class),
                        2));
        var totals =
                jdbc.queryForMap(
                        "SELECT COALESCE(SUM(frozen_cents),0) AS frozen,COALESCE(SUM(debt_cents),0) AS debt FROM merchant_after_sale_account");
        view.setTotalAfterSaleFrozenAmount(
                new java.math.BigDecimal(totals.get("frozen").toString()).movePointLeft(2));
        view.setTotalReceivableAmount(
                new java.math.BigDecimal(totals.get("debt").toString()).movePointLeft(2));
        var start =
                java.time.LocalDate.now(MerchantStatementService.ZONE)
                        .atStartOfDay(MerchantStatementService.ZONE)
                        .withZoneSameInstant(java.time.ZoneOffset.UTC)
                        .toLocalDateTime();
        var amounts = periodAmounts(null, start, java.time.LocalDate.now().atStartOfDay());
        view.setTodaySettlementAmount(
                view.getTodaySettlementAmount().add(java.math.BigDecimal.valueOf(amounts[0], 2)));
        view.setTodayRefundAmount(
                view.getTodayRefundAmount().add(java.math.BigDecimal.valueOf(amounts[1], 2)));
    }

    /** Include pre-journal C facts without re-crediting them; journaled legacy cash is corrected to net entitlement. */
    private long[] periodAmounts(
            List<Long> merchants,
            java.time.LocalDateTime utc,
            java.time.LocalDateTime legacyStart) {
        String ids =
                merchants == null
                        ? ""
                        : String.join(",", Collections.nCopies(merchants.size(), "?"));
        String filter = merchants == null ? "" : " AND l.merchant_id IN (" + ids + ")";
        long[] current =
                jdbc.query(
                        connection -> {
                            var statement =
                                    connection.prepareStatement(
                                            """
                    SELECT COALESCE(SUM(CASE WHEN l.event_type IN ('C_BASELINE','D_BASELINE') THEN l.earned_delta
                        WHEN l.event_type='ORDER_SETTLE' THEN l.earned_delta-COALESCE(r.amount*100,0) ELSE 0 END),0),
                        COALESCE(SUM(CASE WHEN l.event_type IN ('C_ADJUSTMENT','D_ADJUSTMENT') THEN -l.earned_delta
                        WHEN l.event_type='ORDER_REFUND' THEN -l.earned_delta-COALESCE(ABS(r.amount)*100,0) ELSE 0 END),0)
                    FROM merchant_fund_ledger l LEFT JOIN merchant_settlement_record r ON r.merchant_id=l.merchant_id
                        AND r.biz_type='ORDER' AND r.biz_id=l.order_id AND r.type=l.event_type AND r.type IN ('ORDER_SETTLE','ORDER_REFUND')
                    WHERE l.create_time>=?
                    """
                                                    + filter);
                            statement.setQueryTimeout(2);
                            statement.setObject(1, utc);
                            if (merchants != null)
                                for (int i = 0; i < merchants.size(); i++)
                                    statement.setLong(i + 2, merchants.get(i));
                            return statement;
                        },
                        rs -> {
                            rs.next();
                            return new long[] {rs.getLong(1), rs.getLong(2)};
                        });
        String incomeFilter = merchants == null ? "" : " AND i.merchant_id IN (" + ids + ")";
        String refundFilter = merchants == null ? "" : " AND a.merchant_id IN (" + ids + ")";
        long[] historic =
                jdbc.query(
                        connection -> {
                            var statement =
                                    connection.prepareStatement(
                                            """
                    SELECT (SELECT COALESCE(SUM(i.cash_credit_cents+i.frozen_credit_cents+i.debt_offset_cents),0)
                        FROM merchant_order_income i JOIN merchant_settlement_record r ON r.merchant_id=i.merchant_id AND r.biz_type='ORDER'
                            AND r.biz_id=i.order_id AND r.type='C_BASELINE'
                        WHERE r.create_time>=? AND NOT EXISTS (SELECT 1 FROM merchant_fund_ledger l
                            WHERE l.merchant_id=i.merchant_id AND l.order_id=i.order_id AND l.event_type='C_BASELINE')
                    """
                                                    + incomeFilter
                                                    + """
                    ),(SELECT COALESCE(SUM(a.adjustment_cents),0) FROM merchant_settlement_adjustment a
                        JOIN merchant_order_income i ON i.order_id=a.order_id AND i.rule_version='ZERO_COMMISSION_SUBSIDY_TO_MERCHANT_V1'
                        WHERE a.before_baseline=0 AND a.create_time>=? AND NOT EXISTS (SELECT 1 FROM merchant_fund_ledger l
                            WHERE l.merchant_id=a.merchant_id AND l.event_key=CONCAT('D_',SHA2(CONCAT('ADJUST:',a.request_no),256)))
                    """
                                                    + refundFilter
                                                    + ")");
                            statement.setQueryTimeout(2);
                            int position = 1;
                            statement.setObject(position++, legacyStart);
                            if (merchants != null)
                                for (Long id : merchants) statement.setLong(position++, id);
                            statement.setObject(position++, legacyStart);
                            if (merchants != null)
                                for (Long id : merchants) statement.setLong(position++, id);
                            return statement;
                        },
                        rs -> {
                            rs.next();
                            return new long[] {rs.getLong(1), rs.getLong(2)};
                        });
        return new long[] {current[0] + historic[0], current[1] + historic[1]};
    }

    public void opening(Long merchantId) {
        if (ready)
            jdbc.update(
                    "INSERT IGNORE INTO merchant_fund_checkpoint (merchant_id,balances_json) VALUES (?,?)",
                    merchantId,
                    write(snapshot(merchantId)));
    }

    public void record(Long merchantId, String key, String type, Long orderId) {
        record(merchantId, key, type, orderId, null);
    }

    public void record(
            Long merchantId, String key, String type, Long orderId, Long originLedgerId) {
        if (!ready) return;
        String stable = key(key);
        if (jdbc.queryForObject(
                        "SELECT COUNT(*) FROM merchant_fund_ledger WHERE merchant_id=? AND event_key=?",
                        Long.class,
                        merchantId,
                        stable)
                > 0) return;
        String previous =
                jdbc.queryForObject(
                        "SELECT balances_json FROM merchant_fund_checkpoint WHERE merchant_id=? FOR UPDATE",
                        String.class,
                        merchantId);
        Balances before = read(previous), after = snapshot(merchantId);
        long pending = after.pending - before.pending,
                available = after.available - before.available,
                frozen = after.afterSale - before.afterSale,
                withdrawHold = after.withdrawHold - before.withdrawHold,
                debt = after.debt - before.debt,
                withdrawn = after.withdrawn - before.withdrawn,
                earned = after.earned - before.earned;
        if (earned != pending + available + frozen + withdrawHold + withdrawn - debt)
            throw new BusinessException(409, "资金分池变化与应得变化不守恒");
        Long origin = originLedgerId;
        if (origin == null && orderId != null)
            origin =
                    jdbc.queryForObject(
                            "SELECT MIN(id) FROM merchant_fund_ledger WHERE merchant_id=? AND order_id=? AND event_type IN ('D_BASELINE','C_BASELINE','ORDER_SETTLE')",
                            Long.class,
                            merchantId,
                            orderId);
        jdbc.update(
                """
                INSERT INTO merchant_fund_ledger (merchant_id,event_key,event_type,order_id,origin_ledger_id,
                    pending_delta,available_delta,after_sale_delta,withdraw_hold_delta,debt_delta,withdrawn_delta,earned_delta,before_json,after_json)
                VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?)
                """,
                merchantId,
                stable,
                type,
                orderId,
                origin,
                pending,
                available,
                frozen,
                withdrawHold,
                debt,
                withdrawn,
                earned,
                previous,
                write(after));
        if (withdrawalOperations != null
                && withdrawalOperations.ready()
                && "D_RESERVE_RELEASE".equals(type)
                && origin != null)
            jdbc.update(
                    "UPDATE merchant_fund_ledger l JOIN merchant_fund_ledger source ON source.id=? AND source.merchant_id=l.merchant_id SET l.withdraw_id=source.withdraw_id,l.payout_no=source.payout_no WHERE l.merchant_id=? AND l.event_key=?",
                    origin,
                    merchantId,
                    stable);
        jdbc.update(
                "UPDATE merchant_fund_checkpoint SET balances_json=? WHERE merchant_id=?",
                write(after),
                merchantId);
    }

    public void offset(Long merchantId, Long receivableId, String creditKey, long cents) {
        if (ready && cents > 0)
            jdbc.update(
                    "INSERT INTO merchant_receivable_offset (merchant_id,receivable_id,credit_key,amount_cents) VALUES (?,?,?,?)",
                    merchantId,
                    receivableId,
                    key(creditKey),
                    cents);
    }

    /** 仅关联本次资金事务新事实；旧流水不回填。 */
    void annotateWithdrawal(
            Long merchantId, String rawKey, Long withdrawId, boolean payoutRequired) {
        if (withdrawalOperations == null || !withdrawalOperations.ready()) return;
        if (!org.springframework.transaction.support.TransactionSynchronizationManager
                .isActualTransactionActive()) throw new BusinessException(409, "提现资金引用须在原资金事务保存");
        var payout =
                jdbc.queryForList(
                        "SELECT payout_no FROM merchant_withdraw_payout WHERE withdraw_id=? AND merchant_id=?",
                        String.class,
                        withdrawId,
                        merchantId);
        String payoutNo = payout.isEmpty() ? null : payout.getFirst();
        if (payoutRequired && payoutNo == null) throw new BusinessException(409, "原出款引用缺失或门店不匹配");
        int updated =
                jdbc.update(
                        "UPDATE merchant_fund_ledger SET withdraw_id=?,payout_no=? WHERE merchant_id=? AND event_key=? AND (withdraw_id IS NULL OR withdraw_id=?) AND (payout_no IS NULL OR payout_no <=> ?)",
                        withdrawId,
                        payoutNo,
                        merchantId,
                        key(rawKey),
                        withdrawId,
                        payoutNo);
        if (updated != 1) throw new BusinessException(409, "提现资金引用缺失或不匹配");
    }

    public long reserve(Long merchantId, String creditKey, long credit, long remainingDebt) {
        if (!ready || credit == 0 || remainingDebt == 0) return 0;
        jdbc.update(
                "INSERT INTO merchant_credit_reserve (merchant_id,credit_key,pending_cents) VALUES (?,?,?)",
                merchantId,
                key(creditKey),
                credit);
        return credit;
    }

    public long reserved(Long merchantId, String creditKey) {
        if (!ready) return 0;
        return jdbc.queryForObject(
                "SELECT COALESCE(SUM(pending_cents),0) FROM merchant_credit_reserve WHERE merchant_id=? AND credit_key=?",
                Long.class,
                merchantId,
                key(creditKey));
    }

    public Balances snapshot(Long merchantId) {
        return jdbc.queryForObject(
                """
                SELECT (SELECT COALESCE(SUM(pending_cents),0) FROM merchant_settlement_item WHERE merchant_id=a.merchant_id)
                       +(SELECT COALESCE(SUM(pending_cents),0) FROM merchant_credit_reserve WHERE merchant_id=a.merchant_id),
                    CAST(a.available_balance*100 AS SIGNED),COALESCE(s.frozen_cents,0),CAST(a.pending_balance*100 AS SIGNED),
                    COALESCE(s.debt_cents,0),CAST(a.withdrawn_amount*100 AS SIGNED),CAST(a.settled_amount*100 AS SIGNED)
                FROM merchant_account a LEFT JOIN merchant_after_sale_account s ON s.merchant_id=a.merchant_id WHERE a.merchant_id=?
                """,
                (rs, n) ->
                        new Balances(
                                rs.getLong(1),
                                rs.getLong(2),
                                rs.getLong(3),
                                rs.getLong(4),
                                rs.getLong(5),
                                rs.getLong(6),
                                rs.getLong(7)),
                merchantId);
    }

    public String write(Balances value) {
        try {
            return json.writeValueAsString(value);
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    public Balances read(String value) {
        try {
            return json.readValue(value, Balances.class);
        } catch (Exception ex) {
            throw new IllegalStateException("Invalid ledger balances", ex);
        }
    }

    public static String key(String raw) {
        try {
            return "D_"
                    + HexFormat.of()
                            .formatHex(
                                    MessageDigest.getInstance("SHA-256")
                                            .digest(raw.getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }
}
