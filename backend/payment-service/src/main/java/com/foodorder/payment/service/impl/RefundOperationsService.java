package com.foodorder.payment.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.foodorder.common.exception.BusinessException;
import com.foodorder.common.web.PageSupport;
import com.foodorder.payment.config.RefundProtocolCapabilities;
import com.foodorder.payment.dto.RefundRecoveryCommand;
import com.foodorder.payment.entity.PaymentOrder;
import com.foodorder.payment.entity.PaymentRefund;
import com.foodorder.payment.entity.PaymentRefundBudget;
import com.foodorder.payment.entity.PaymentRefundProtocol;
import com.foodorder.payment.mapper.PaymentOrderMapper;
import com.foodorder.payment.mapper.PaymentRefundBudgetMapper;
import com.foodorder.payment.mapper.PaymentRefundMapper;
import com.foodorder.payment.mapper.PaymentRefundProtocolMapper;
import com.foodorder.payment.vo.RefundBudgetCheckVO;
import com.foodorder.payment.vo.RefundProtocolVO;
import com.foodorder.payment.vo.RefundRecoveryVO;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Objects;

@Service
public class RefundOperationsService {
    private static final ObjectMapper JSON = new ObjectMapper();
    private final PaymentOrderMapper payments;
    private final PaymentRefundMapper refunds;
    private final PaymentRefundBudgetMapper budgets;
    private final PaymentRefundProtocolMapper protocols;
    private final JdbcTemplate jdbc;
    private final TransactionTemplate transactions;
    private final boolean ready;
    private final boolean auditReady;

    public RefundOperationsService(
            PaymentOrderMapper payments,
            PaymentRefundMapper refunds,
            PaymentRefundBudgetMapper budgets,
            PaymentRefundProtocolMapper protocols,
            JdbcTemplate jdbc,
            TransactionTemplate transactions,
            RefundProtocolCapabilities capabilities) {
        this.payments = payments;
        this.refunds = refunds;
        this.budgets = budgets;
        this.protocols = protocols;
        this.jdbc = jdbc;
        this.transactions = transactions;
        ready = capabilities.ready();
        auditReady =
                Integer.valueOf(1)
                        .equals(
                                jdbc.queryForObject(
                                        "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE() AND table_name='payment_refund_recovery_action'",
                                        Integer.class));
    }

    public Page<RefundProtocolVO> protocols(Long orderId, Long current, Long size) {
        requireReady();
        require(
                payments.selectOne(
                                new LambdaQueryWrapper<PaymentOrder>()
                                        .eq(PaymentOrder::getOrderId, orderId))
                        != null,
                404,
                "原支付不存在");
        // 聚合范围通过预算锚点关联，不按订单取首笔退款。
        var page =
                new Page<PaymentRefundProtocol>(
                        PageSupport.current(current), PageSupport.size(size));
        var query =
                new LambdaQueryWrapper<PaymentRefundProtocol>()
                        .inSql(
                                PaymentRefundProtocol::getBudgetId,
                                "SELECT id FROM payment_refund_budget WHERE order_id="
                                        + positive(orderId))
                        .orderByAsc(PaymentRefundProtocol::getRefundId);
        var records = protocols.selectPage(page, query);
        var result =
                new Page<RefundProtocolVO>(
                        records.getCurrent(), records.getSize(), records.getTotal());
        result.setRecords(
                records.getRecords().stream().map(PaymentVoMapper.INSTANCE::protocol).toList());
        return result;
    }

    /** 仅核对支付库记录；钱包、订单及商家跨库核对由阶段全链路报告另外标识，不能混为通过。 */
    public List<RefundBudgetCheckVO> check(Long orderId) {
        requireReady();
        positive(orderId);
        return transactions.execute(
                tx -> {
                    lockPayment(orderId);
                    var records =
                            budgets.selectList(
                                    new LambdaQueryWrapper<PaymentRefundBudget>()
                                            .eq(PaymentRefundBudget::getOrderId, orderId)
                                            .orderByAsc(PaymentRefundBudget::getId)
                                            .last("LIMIT 101 FOR UPDATE"));
                    require(records.size() <= 100, 400, "支付尝试较多，需分批核对");
                    return records.stream().map(this::checkBudget).toList();
                });
    }

    public RefundRecoveryVO resume(
            Long actorId, Long orderId, Long refundId, RefundRecoveryCommand command) {
        requireReady();
        require(auditReady, 503, "退款人工恢复审计能力未安装");
        require(
                actorId != null
                        && actorId > 0
                        && command != null
                        && command.requestNo() != null
                        && command.requestNo().matches("[A-Za-z0-9_-]{1,64}")
                        && command.expectedRetryCount() != null
                        && command.expectedRetryCount() >= 0
                        && command.reason() != null
                        && !command.reason().isBlank()
                        && command.reason().length() <= 120,
                400,
                "退款恢复参数无效");
        String digest = digest(Arrays.asList(actorId, orderId, refundId, command));
        return transactions.execute(
                tx -> {
                    lockPayment(orderId);
                    var previous =
                            jdbc.queryForList(
                                    "SELECT request_digest,result_json FROM payment_refund_recovery_action WHERE order_id=? AND request_no=?",
                                    orderId,
                                    command.requestNo());
                    if (!previous.isEmpty()) {
                        require(
                                digest.equals(previous.getFirst().get("request_digest")),
                                409,
                                "恢复原请求不能改变参数或操作者");
                        return decode(previous.getFirst().get("result_json").toString());
                    }
                    var hint = protocols.selectById(refundId);
                    require(hint != null, 404, "原独立退款不存在");
                    var budget = budgets.selectById(hint.getBudgetId());
                    require(
                            budget != null && Objects.equals(orderId, budget.getOrderId()),
                            404,
                            "原退款不属于该订单");
                    budget = budgets.lockById(budget.getId());
                    require(checkBudget(budget).balanced(), 409, "原退款预算或流水有差异，需先核实");
                    var protocol = protocols.lockById(refundId);
                    var refund =
                            refunds.selectOne(
                                    new LambdaQueryWrapper<PaymentRefund>()
                                            .eq(PaymentRefund::getId, refundId)
                                            .last("FOR UPDATE"));
                    require(
                            protocol != null
                                    && "MANUAL_REVIEW".equals(protocol.getStatus())
                                    && protocol.getClaimToken() == null
                                    && protocol.getClaimUntil() == null
                                    && Objects.equals(
                                            protocol.getRetryCount(), command.expectedRetryCount())
                                    && refund != null
                                    && !"REFUNDED".equals(refund.getStatus()),
                            409,
                            "原退款状态或次数已变化，请刷新复核");
                    var result = new RefundRecoveryVO(refundId, protocol.getRequestNo(), "UNKNOWN");
                    LocalDateTime now = LocalDateTime.now();
                    require(
                            protocols.update(
                                            null,
                                            new UpdateWrapper<PaymentRefundProtocol>()
                                                    .eq("refund_id", refundId)
                                                    .eq("status", "MANUAL_REVIEW")
                                                    .eq("retry_count", command.expectedRetryCount())
                                                    .set("status", "UNKNOWN")
                                                    .set("retry_count", 0)
                                                    .set("last_error", null)
                                                    .set("claim_token", null)
                                                    .set("claim_until", null)
                                                    .set("next_retry_time", null)
                                                    .set("update_time", now))
                                    == 1,
                            409,
                            "退款恢复状态已变化");
                    require(
                            refunds.update(
                                            null,
                                            new UpdateWrapper<PaymentRefund>()
                                                    .eq("id", refundId)
                                                    .ne("status", "REFUNDED")
                                                    .set("status", "UNKNOWN")
                                                    .set("retry_count", 0)
                                                    .set("last_error", null)
                                                    .set("update_time", now))
                                    == 1,
                            409,
                            "原退款流水状态已变化");
                    require(
                            jdbc.update(
                                            """
                    INSERT INTO payment_refund_recovery_action(order_id,refund_id,actor_id,request_no,request_digest,original_request_no,
                    previous_retry_count,previous_error,reason,result_json,create_time) VALUES(?,?,?,?,?,?,?,?,?,?,?)
                    """,
                                            orderId,
                                            refundId,
                                            actorId,
                                            command.requestNo(),
                                            digest,
                                            protocol.getRequestNo(),
                                            protocol.getRetryCount(),
                                            protocol.getLastError(),
                                            command.reason(),
                                            encode(result),
                                            now)
                                    == 1,
                            409,
                            "退款恢复审计保存失败");
                    return result;
                });
    }

    private RefundBudgetCheckVO checkBudget(PaymentRefundBudget budget) {
        var row =
                jdbc.queryForMap(
                        """
                SELECT COALESCE(SUM(CASE WHEN p.status='REFUNDED' THEN p.amount_cents ELSE 0 END),0) AS refunded,
                    COALESCE(SUM(CASE WHEN p.status<>'REFUNDED' THEN p.amount_cents ELSE 0 END),0) AS reserved,
                    COALESCE(SUM(CASE WHEN r.id IS NULL OR NOT (r.amount*100<=>p.amount_cents) THEN 1 ELSE 0 END),0) AS amount_mismatch,
                    COALESCE(SUM(CASE WHEN r.id IS NULL OR NOT (r.order_id<=>b.order_id) OR NOT (r.user_id<=>b.user_id) OR NOT (r.request_no<=>p.request_no)
                        OR NOT (r.pay_no<=>b.pay_no) OR NOT (p.status<=>r.status) THEN 1 ELSE 0 END),0) AS state_mismatch
                FROM payment_refund_protocol p JOIN payment_refund_budget b ON b.id=p.budget_id
                LEFT JOIN payment_refund r ON r.id=p.refund_id WHERE p.budget_id=?
                """,
                        budget.getId());
        long orphan =
                jdbc.queryForObject(
                        """
                SELECT COUNT(*) FROM payment_refund r LEFT JOIN payment_refund_protocol p ON p.refund_id=r.id
                WHERE r.order_id=? AND r.pay_no=? AND LEFT(r.request_no,5)='ASV2_' AND p.refund_id IS NULL
                """,
                        Long.class,
                        budget.getOrderId(),
                        budget.getPayNo());
        long refunded = value(row, "refunded"),
                reserved = value(row, "reserved"),
                amount = value(row, "amount_mismatch"),
                state = value(row, "state_mismatch") + orphan;
        boolean balanced =
                refunded == budget.getRefundedCents()
                        && reserved == budget.getReservedCents()
                        && amount == 0
                        && state == 0
                        && refunded >= 0
                        && reserved >= 0
                        && refunded + reserved <= budget.getPaidCents();
        return new RefundBudgetCheckVO(
                budget.getId(),
                budget.getPayNo(),
                budget.getPayAttempt(),
                budget.getPaidCents(),
                budget.getRefundedCents(),
                budget.getReservedCents(),
                refunded,
                reserved,
                amount,
                state,
                balanced);
    }

    private void lockPayment(Long orderId) {
        require(
                payments.selectOne(
                                new LambdaQueryWrapper<PaymentOrder>()
                                        .eq(PaymentOrder::getOrderId, orderId)
                                        .last("FOR UPDATE"))
                        != null,
                404,
                "原支付不存在");
    }

    private static long positive(Long id) {
        require(id != null && id > 0, 400, "订单标识无效");
        return id;
    }

    private static long value(Map<String, Object> row, String key) {
        return new java.math.BigDecimal(row.get(key).toString()).longValueExact();
    }

    private void requireReady() {
        require(ready, 503, "独立退款能力未安装");
    }

    private static String digest(Object value) {
        try {
            return HexFormat.of()
                    .formatHex(
                            MessageDigest.getInstance("SHA-256")
                                    .digest(encode(value).getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static String encode(Object value) {
        try {
            return JSON.writeValueAsString(value);
        } catch (Exception ex) {
            throw new BusinessException(409, "恢复审计不能序列化");
        }
    }

    private static RefundRecoveryVO decode(String value) {
        try {
            return JSON.readValue(value, RefundRecoveryVO.class);
        } catch (Exception ex) {
            throw new BusinessException(409, "恢复原审计无法读取");
        }
    }

    private static void require(boolean condition, int code, String message) {
        if (!condition) throw new BusinessException(code, message);
    }
}
