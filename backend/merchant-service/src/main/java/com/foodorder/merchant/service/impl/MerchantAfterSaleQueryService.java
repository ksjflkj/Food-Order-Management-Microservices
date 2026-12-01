package com.foodorder.merchant.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.foodorder.common.exception.BusinessException;
import com.foodorder.common.web.PageSupport;
import com.foodorder.merchant.config.MerchantAfterSaleCapabilities;
import com.foodorder.merchant.entity.MerchantReceivable;
import com.foodorder.merchant.entity.MerchantSettlementAdjustment;
import com.foodorder.merchant.mapper.MerchantAccountMapper;
import com.foodorder.merchant.mapper.MerchantMapper;
import com.foodorder.merchant.mapper.MerchantOrderIncomeMapper;
import com.foodorder.merchant.mapper.MerchantReceivableMapper;
import com.foodorder.merchant.mapper.MerchantSettlementAdjustmentMapper;
import com.foodorder.merchant.vo.AfterSaleSettlementAdjustmentVO;
import com.foodorder.merchant.vo.AfterSaleSettlementCheckVO;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** 在既有账户锚点内读取逐笔和累计事实；差异只展示，不自动改钱。 */
@Service
public class MerchantAfterSaleQueryService {
    private final MerchantMapper merchants;
    private final MerchantAccountMapper accounts;
    private final MerchantOrderIncomeMapper incomes;
    private final MerchantSettlementAdjustmentMapper adjustments;
    private final MerchantReceivableMapper receivables;
    private final JdbcTemplate jdbc;
    private final TransactionTemplate transactions;
    private final boolean ready;
    private final boolean settlementReady;

    public MerchantAfterSaleQueryService(
            MerchantMapper merchants,
            MerchantAccountMapper accounts,
            MerchantOrderIncomeMapper incomes,
            MerchantSettlementAdjustmentMapper adjustments,
            MerchantReceivableMapper receivables,
            JdbcTemplate jdbc,
            PlatformTransactionManager manager,
            MerchantAfterSaleCapabilities capabilities) {
        this.merchants = merchants;
        this.accounts = accounts;
        this.incomes = incomes;
        this.adjustments = adjustments;
        this.receivables = receivables;
        this.jdbc = jdbc;
        ready = capabilities.ready();
        transactions = new TransactionTemplate(manager);
        transactions.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        settlementReady =
                Integer.valueOf(1)
                        .equals(
                                jdbc.queryForObject(
                                        "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE() AND table_name='merchant_settlement_net_adjustment'",
                                        Integer.class));
    }

    public AfterSaleSettlementCheckVO check(
            String role, Long actor, Long merchantId, Long orderId) {
        authorize(role, actor, merchantId, orderId);
        return transactions.execute(
                tx -> {
                    if (accounts.selectByIdForUpdate(merchantId) == null) return null;
                    var income = incomes.selectById(orderId);
                    if (income == null) return null;
                    require(Objects.equals(merchantId, income.getMerchantId()), 403, "订单结算不属于该门店");
                    var row =
                            jdbc.queryForMap(
                                    """
                    SELECT COALESCE(SUM(a.adjustment_cents),0) AS adjusted, COALESCE(SUM(a.user_refund_cents),0) AS user_refund,
                        COALESCE(SUM(a.subsidy_withdrawal_cents),0) AS subsidy, COALESCE(SUM(a.available_debit_cents),0) AS cash,
                        COALESCE(SUM(a.frozen_consumed_cents),0) AS frozen, COALESCE(SUM(a.debt_added_cents),0) AS debt,
                        COALESCE(SUM(r.remaining_cents),0) AS remaining_debt,
                        COALESCE(SUM(CASE WHEN a.adjustment_cents<>a.user_refund_cents+a.subsidy_withdrawal_cents
                            OR (a.before_baseline=1 AND a.available_debit_cents+a.frozen_consumed_cents+a.debt_added_cents<>0)
                            OR (a.before_baseline=0 AND a.available_debit_cents+a.frozen_consumed_cents+a.debt_added_cents<>%s)
                            THEN 1 ELSE 0 END),0) AS adjustment_mismatch,
                        COALESCE(SUM(CASE WHEN (a.debt_added_cents>0 AND (r.id IS NULL OR r.original_cents<>a.debt_added_cents
                            OR r.merchant_id<>a.merchant_id OR r.remaining_cents<0 OR r.remaining_cents>r.original_cents))
                            OR (a.debt_added_cents=0 AND r.id IS NOT NULL) THEN 1 ELSE 0 END),0) AS debt_mismatch
                    FROM merchant_settlement_adjustment a %s LEFT JOIN merchant_receivable r ON r.adjustment_id=a.id
                    WHERE a.order_id=? AND a.merchant_id=?
                    """
                                            .formatted(
                                                    settlementReady
                                                            ? "COALESCE(n.net_cents,a.adjustment_cents)"
                                                            : "a.adjustment_cents",
                                                    settlementReady
                                                            ? "LEFT JOIN merchant_settlement_net_adjustment n ON n.adjustment_id=a.id"
                                                            : ""),
                                    orderId,
                                    merchantId);
                    var aggregate =
                            jdbc.queryForMap(
                                    """
                    SELECT s.frozen_cents,s.debt_cents,
                        (SELECT COALESCE(SUM(h.frozen_cents),0) FROM merchant_settlement_hold h WHERE h.merchant_id=s.merchant_id) AS frozen_source,
                        (SELECT COALESCE(SUM(r.remaining_cents),0) FROM merchant_receivable r WHERE r.merchant_id=s.merchant_id) AS debt_source
                    FROM merchant_after_sale_account s WHERE s.merchant_id=?
                    """,
                                    merchantId);
                    long actual = value(row, "adjusted"),
                            mismatch = value(row, "adjustment_mismatch"),
                            debtMismatch = value(row, "debt_mismatch");
                    long frozen = value(aggregate, "frozen_cents"),
                            frozenSource = value(aggregate, "frozen_source"),
                            debt = value(aggregate, "debt_cents"),
                            debtSource = value(aggregate, "debt_source");
                    boolean balanced =
                            income.getAdjustedCents() == actual
                                    && actual >= 0
                                    && actual <= income.getBaselineCents()
                                    && mismatch == 0
                                    && debtMismatch == 0
                                    && frozen == frozenSource
                                    && debt == debtSource;
                    long remaining = income.getBaselineCents() - actual;
                    if (com.foodorder.common.settlement.SettlementRule.isD(
                            income.getRuleVersion())) {
                        var net =
                                jdbc.queryForMap(
                                        "SELECT gross_cents,commission_cents,net_adjusted_cents FROM merchant_settlement_item WHERE order_id=?",
                                        orderId);
                        long actualNet =
                                jdbc.queryForObject(
                                        "SELECT COALESCE(SUM(n.net_cents),0) FROM merchant_settlement_net_adjustment n JOIN merchant_settlement_adjustment a ON a.id=n.adjustment_id WHERE a.order_id=?",
                                        Long.class,
                                        orderId);
                        balanced =
                                balanced
                                        && value(net, "gross_cents") == income.getBaselineCents()
                                        && value(net, "net_adjusted_cents") == actualNet;
                        remaining =
                                value(net, "gross_cents")
                                        - value(net, "commission_cents")
                                        - value(net, "net_adjusted_cents");
                    }
                    return new AfterSaleSettlementCheckVO(
                            orderId,
                            merchantId,
                            income.getRuleVersion(),
                            Boolean.TRUE.equals(income.getBaselineReceived()),
                            income.getBaselineCents(),
                            income.getAdjustedCents(),
                            actual,
                            value(row, "user_refund"),
                            value(row, "subsidy"),
                            remaining,
                            value(row, "cash"),
                            value(row, "frozen"),
                            value(row, "debt"),
                            value(row, "remaining_debt"),
                            mismatch,
                            debtMismatch,
                            frozen,
                            frozenSource,
                            debt,
                            debtSource,
                            balanced);
                });
    }

    public Page<AfterSaleSettlementAdjustmentVO> page(
            String role, Long actor, Long merchantId, Long orderId, Long current, Long size) {
        authorize(role, actor, merchantId, orderId);
        return transactions.execute(
                tx -> {
                    accounts.selectByIdForUpdate(merchantId);
                    var page =
                            adjustments.selectPage(
                                    new Page<>(
                                            PageSupport.current(current), PageSupport.size(size)),
                                    new LambdaQueryWrapper<MerchantSettlementAdjustment>()
                                            .eq(
                                                    MerchantSettlementAdjustment::getMerchantId,
                                                    merchantId)
                                            .eq(MerchantSettlementAdjustment::getOrderId, orderId)
                                            .orderByDesc(MerchantSettlementAdjustment::getId));
                    var result =
                            new Page<AfterSaleSettlementAdjustmentVO>(
                                    page.getCurrent(), page.getSize(), page.getTotal());
                    if (page.getRecords().isEmpty()) {
                        result.setRecords(List.of());
                        return result;
                    }
                    var debts =
                            receivables.selectList(
                                    new LambdaQueryWrapper<MerchantReceivable>()
                                            .eq(MerchantReceivable::getMerchantId, merchantId)
                                            .in(
                                                    MerchantReceivable::getAdjustmentId,
                                                    page.getRecords().stream()
                                                            .map(
                                                                    MerchantSettlementAdjustment
                                                                            ::getId)
                                                            .toList())
                                            .last("LIMIT 100"));
                    Map<Long, Long> remaining = new HashMap<>();
                    debts.forEach(
                            row -> remaining.put(row.getAdjustmentId(), row.getRemainingCents()));
                    result.setRecords(
                            page.getRecords().stream()
                                    .map(
                                            row -> {
                                                var vo =
                                                        MerchantAfterSaleVoMapper.INSTANCE
                                                                .adjustmentDetail(row);
                                                vo.setRemainingDebtCents(
                                                        remaining.getOrDefault(row.getId(), 0L));
                                                return vo;
                                            })
                                    .toList());
                    return result;
                });
    }

    private void authorize(String role, Long actor, Long merchantId, Long orderId) {
        require(actor != null && actor > 0, 401, "用户未登录");
        require(
                merchantId != null && merchantId > 0 && orderId != null && orderId > 0,
                400,
                "门店或订单标识无效");
        if (!"ADMIN".equals(role)) {
            require("MERCHANT".equals(role), 403, "无权查询商家结算");
            var merchant = merchants.selectById(merchantId);
            require(
                    merchant != null && Objects.equals(merchant.getUserId(), actor),
                    403,
                    "无权查询该门店");
        }
        require(ready, 503, "独立售后结算能力未安装");
        var income = incomes.selectById(orderId);
        require(
                income == null || Objects.equals(income.getMerchantId(), merchantId),
                403,
                "订单结算不属于该门店");
    }

    private static long value(Map<String, Object> row, String key) {
        return new java.math.BigDecimal(row.get(key).toString()).longValueExact();
    }

    private static void require(boolean condition, int code, String message) {
        if (!condition) throw new BusinessException(code, message);
    }
}
