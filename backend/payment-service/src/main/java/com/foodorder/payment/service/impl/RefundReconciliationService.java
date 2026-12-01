package com.foodorder.payment.service.impl;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.foodorder.common.exception.BusinessException;
import com.foodorder.common.result.OutcomeStatus;
import com.foodorder.common.result.Result;
import com.foodorder.common.web.PageSupport;
import com.foodorder.payment.client.OrderInternalClient;
import com.foodorder.payment.client.WalletInternalClient;
import com.foodorder.payment.client.dto.AfterSaleRefundFactDTO;
import com.foodorder.payment.client.dto.WalletRefundOriginFactDTO;
import com.foodorder.payment.client.dto.WalletTransactionDTO;
import com.foodorder.payment.mapper.PaymentRefundBudgetMapper;
import com.foodorder.payment.mapper.PaymentRefundMapper;
import com.foodorder.payment.mapper.PaymentRefundProtocolMapper;
import com.foodorder.payment.vo.RefundReconciliationVO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Objects;

/** 逐退款读取支付、钱包、售后原事实；报告差异不再次退款，也不覆盖业务状态。 */
@Service
@Slf4j
public class RefundReconciliationService {
    private final PaymentRefundMapper refunds;
    private final PaymentRefundBudgetMapper budgets;
    private final PaymentRefundProtocolMapper protocols;
    private final WalletInternalClient wallet;
    private final OrderInternalClient orders;
    private final RefundOperationsService operations;
    private final JdbcTemplate jdbc;
    private final boolean ready;

    public RefundReconciliationService(
            PaymentRefundMapper refunds,
            PaymentRefundBudgetMapper budgets,
            PaymentRefundProtocolMapper protocols,
            WalletInternalClient wallet,
            OrderInternalClient orders,
            RefundOperationsService operations,
            JdbcTemplate jdbc) {
        this.refunds = refunds;
        this.budgets = budgets;
        this.protocols = protocols;
        this.wallet = wallet;
        this.orders = orders;
        this.operations = operations;
        this.jdbc = jdbc;
        ready =
                jdbc.queryForObject(
                                "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE() AND table_name='payment_refund_reconcile_record'",
                                Integer.class)
                        == 1;
    }

    public int reconcile(Long orderId) {
        requireReady();
        require(orderId != null && orderId > 0, "订单标识无效");
        // 单订单上限显式拒绝，不用首笔记录或截断后的部分金额冒充累计核对。
        List<Long> ids =
                jdbc.queryForList(
                        """
                SELECT p.refund_id FROM payment_refund_protocol p JOIN payment_refund_budget b ON b.id=p.budget_id
                WHERE b.order_id=? ORDER BY p.refund_id LIMIT 501
                """,
                        Long.class,
                        orderId);
        require(ids.size() <= 500, "本订单退款超过单批核对上限，需专项核查");
        var local = operations.check(orderId);
        int count = 0;
        for (Long id : ids) {
            try {
                var protocol = protocols.selectById(id);
                var budget = budgets.selectById(protocol.getBudgetId());
                var refund = refunds.selectById(id);
                LocalDateTime started = LocalDateTime.now().truncatedTo(ChronoUnit.MICROS);
                if (refund == null) {
                    save(
                            id,
                            orderId,
                            protocol.getBudgetId(),
                            protocol.getAfterSaleNo(),
                            budget.getPayNo(),
                            budget.getPayAttempt(),
                            protocol.getAmountCents(),
                            null,
                            null,
                            budget.getRefundedCents(),
                            null,
                            "LOCAL_REFUND_MISSING",
                            null,
                            started);
                    count++;
                    continue;
                }
                WalletTransactionDTO credit = null, debit = null;
                AfterSaleRefundFactDTO fact = null;
                String error = null;
                WalletRefundOriginFactDTO origin = null;
                try {
                    credit =
                            data(
                                    wallet.findTransaction(
                                            "WALLET_REFUND_V2_" + refund.getRefundNo()));
                    debit = data(wallet.findTransaction(budget.getOriginalPayRequestNo()));
                    if (credit != null) origin = data(wallet.refundOrigin(credit.getRequestNo()));
                    fact =
                            data(
                                    orders.afterSaleRefundFact(
                                            orderId,
                                            budget.getUserId(),
                                            protocol.getAfterSaleNo()));
                } catch (Exception unavailable) {
                    error = "REMOTE_FACT_UNKNOWN";
                }
                Long walletCents =
                        credit == null || credit.getAmount() == null
                                ? null
                                : cents(credit.getAmount());
                Long orderCents =
                        fact == null || fact.userRefund() == null ? null : cents(fact.userRefund());
                String verdict = "MATCHED", detail = null;
                if (local.stream()
                        .noneMatch(
                                row -> row.budgetId().equals(budget.getId()) && row.balanced())) {
                    verdict = "LOCAL_BUDGET_MISMATCH";
                } else if (error != null) {
                    verdict = "UNKNOWN";
                    detail = error;
                } else if (!"BALANCE".equals(refund.getChannel())) {
                    verdict = "UNKNOWN";
                    detail = "NO_REAL_WALLET_CHANNEL";
                } else if (!matches(
                        debit,
                        "PAY",
                        budget.getUserId(),
                        budget.getOriginalPayRequestNo(),
                        budget.getOriginalBizNo(),
                        budget.getPaidCents())) {
                    verdict = "ORIGINAL_DEBIT_MISMATCH";
                } else if (credit != null
                        && !matches(
                                credit,
                                "REFUND",
                                budget.getUserId(),
                                "WALLET_REFUND_V2_" + refund.getRefundNo(),
                                budget.getOriginalBizNo(),
                                protocol.getAmountCents())) {
                    verdict = "WALLET_REFUND_MISMATCH";
                } else if (credit != null
                        && (origin == null
                                || !Objects.equals(origin.refundRequestNo(), credit.getRequestNo())
                                || !Objects.equals(
                                        origin.originalPayRequestNo(),
                                        budget.getOriginalPayRequestNo())
                                || origin.originalPayTransactionId() == null)) {
                    verdict = "WALLET_ORIGIN_MISMATCH";
                } else if (fact == null
                        || !Objects.equals(fact.orderId(), orderId)
                        || !Objects.equals(fact.userId(), budget.getUserId())
                        || !Objects.equals(fact.afterSaleNo(), protocol.getAfterSaleNo())
                        || !Objects.equals(fact.paymentRequestNo(), protocol.getRequestNo())
                        || !Objects.equals(fact.payNo(), budget.getPayNo())
                        || !Objects.equals(fact.payAttempt(), budget.getPayAttempt())
                        || !Objects.equals(orderCents, protocol.getAmountCents())) {
                    verdict = "ORDER_PLAN_MISMATCH";
                } else if (!"REFUNDED".equals(protocol.getStatus())) {
                    verdict = "PENDING";
                    detail = "PAYMENT_RESULT_UNRESOLVED";
                } else if (credit == null) {
                    verdict = "WALLET_REFUND_MISSING";
                } else if (!"REFUNDED".equals(fact.status())) {
                    verdict = "PENDING";
                    detail = "ORDER_NOTIFICATION_PENDING";
                } else if (!Objects.equals(refund.getRefundNo(), fact.refundNo())) {
                    verdict = "ORDER_REFUND_ID_MISMATCH";
                } else if (!Objects.equals(
                        budget.getRefundedCents(), fact.cumulativeRefundCents())) {
                    verdict = "CUMULATIVE_REFUND_MISMATCH";
                }
                var latest = protocols.selectById(id);
                var latestBudget = budgets.selectById(budget.getId());
                if (!Objects.equals(latest.getStatus(), protocol.getStatus())
                        || !Objects.equals(
                                latestBudget.getRefundedCents(), budget.getRefundedCents())
                        || !Objects.equals(
                                latestBudget.getReservedCents(), budget.getReservedCents())) {
                    verdict = "PENDING";
                    detail = "LOCAL_FACT_CHANGED_RECHECK";
                }
                save(
                        id,
                        orderId,
                        protocol.getBudgetId(),
                        protocol.getAfterSaleNo(),
                        budget.getPayNo(),
                        budget.getPayAttempt(),
                        protocol.getAmountCents(),
                        walletCents,
                        orderCents,
                        budget.getRefundedCents(),
                        fact == null ? null : fact.cumulativeRefundCents(),
                        verdict,
                        detail,
                        started);
                count++;
            } catch (Exception failure) {
                log.warn("单笔退款对账未完成，refundId={}, type={}", id, failure.getClass().getSimpleName());
            }
        }
        return count;
    }

    public Page<RefundReconciliationVO> page(Long orderId, Long current, Long size) {
        requireReady();
        require(orderId != null && orderId > 0, "订单标识无效");
        long page = PageSupport.current(current), limit = PageSupport.size(size);
        var result =
                new Page<RefundReconciliationVO>(
                        page,
                        limit,
                        jdbc.queryForObject(
                                "SELECT COUNT(*) FROM payment_refund_reconcile_record WHERE order_id=?",
                                Long.class,
                                orderId));
        result.setRecords(
                jdbc.query(
                        "SELECT * FROM payment_refund_reconcile_record WHERE order_id=? ORDER BY refund_id DESC LIMIT ? OFFSET ?",
                        (row, index) ->
                                new RefundReconciliationVO(
                                        row.getLong("refund_id"),
                                        row.getLong("order_id"),
                                        row.getString("after_sale_no"),
                                        row.getString("pay_no"),
                                        row.getInt("pay_attempt"),
                                        row.getLong("payment_cents"),
                                        row.getObject("wallet_cents", Long.class),
                                        row.getObject("order_cents", Long.class),
                                        row.getLong("payment_cumulative_cents"),
                                        row.getObject("order_cumulative_cents", Long.class),
                                        row.getString("verdict"),
                                        row.getString("detail"),
                                        row.getTimestamp("checked_time").toLocalDateTime()),
                        orderId,
                        limit,
                        (page - 1) * limit));
        return result;
    }

    public int scan(int limit) {
        if (!ready) return 0;
        var candidates =
                jdbc.queryForList(
                        """
                SELECT DISTINCT b.order_id FROM payment_refund_protocol p JOIN payment_refund_budget b ON b.id=p.budget_id
                LEFT JOIN payment_refund_reconcile_record r ON r.refund_id=p.refund_id
                WHERE p.create_time<=? AND (r.refund_id IS NULL OR r.checked_time<=?)
                ORDER BY b.order_id LIMIT ?
                """,
                        Long.class,
                        LocalDateTime.now().minusMinutes(10),
                        LocalDateTime.now().minusHours(1),
                        Math.min(25, Math.max(1, limit)));
        int checked = 0;
        for (var id : candidates) {
            try {
                checked += reconcile(id);
            } catch (Exception ex) {
                log.warn("订单逐笔退款核对未完成，orderId={}, type={}", id, ex.getClass().getSimpleName());
            }
        }
        return checked;
    }

    private void save(Object... parameters) {
        jdbc.update(
                """
                INSERT INTO payment_refund_reconcile_record(refund_id,order_id,budget_id,after_sale_no,pay_no,pay_attempt,payment_cents,
                    wallet_cents,order_cents,payment_cumulative_cents,order_cumulative_cents,verdict,detail,checked_time)
                VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?) ON DUPLICATE KEY UPDATE
                    wallet_cents=IF(checked_time<=VALUES(checked_time),VALUES(wallet_cents),wallet_cents),
                    order_cents=IF(checked_time<=VALUES(checked_time),VALUES(order_cents),order_cents),
                    payment_cumulative_cents=IF(checked_time<=VALUES(checked_time),VALUES(payment_cumulative_cents),payment_cumulative_cents),
                    order_cumulative_cents=IF(checked_time<=VALUES(checked_time),VALUES(order_cumulative_cents),order_cumulative_cents),
                    verdict=IF(checked_time<=VALUES(checked_time),VALUES(verdict),verdict),detail=IF(checked_time<=VALUES(checked_time),VALUES(detail),detail),
                    checked_time=GREATEST(checked_time,VALUES(checked_time))
                """,
                parameters);
    }

    private static boolean matches(
            WalletTransactionDTO row,
            String type,
            Long user,
            String request,
            String biz,
            Long amount) {
        return row != null
                && Objects.equals(type, row.getType())
                && Objects.equals(user, row.getUserId())
                && Objects.equals(request, row.getRequestNo())
                && Objects.equals(biz, row.getBizNo())
                && row.getAmount() != null
                && Objects.equals(amount, cents(row.getAmount()))
                && row.getTransactionNo() != null
                && !row.getTransactionNo().isBlank();
    }

    private static Long cents(java.math.BigDecimal amount) {
        try {
            return amount.movePointRight(2).longValueExact();
        } catch (ArithmeticException invalid) {
            return -1L;
        }
    }

    private static <T> T data(Result<T> response) {
        if (response == null
                || response.getCode() != 200
                || response.getOutcome() != null && response.getOutcome() != OutcomeStatus.SUCCESS)
            throw BusinessException.fromResult(response, "资金事实查询未知");
        return response.getData();
    }

    private void requireReady() {
        require(ready, "逐退款对账迁移尚未安装");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new BusinessException(409, message);
    }
}
