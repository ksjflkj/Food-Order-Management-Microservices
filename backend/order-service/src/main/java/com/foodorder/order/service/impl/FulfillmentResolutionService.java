package com.foodorder.order.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.foodorder.order.config.FulfillmentResolutionProperties;
import com.foodorder.order.dto.FulfillmentCommand;
import com.foodorder.order.dto.FulfillmentResolutionInput;
import com.foodorder.order.entity.Order;
import com.foodorder.order.entity.OrderFulfillment;
import com.foodorder.order.mapper.OrderAfterSaleAccountMapper;
import com.foodorder.order.mapper.OrderFulfillmentMapper;
import com.foodorder.order.mapper.OrderMapper;
import com.foodorder.order.vo.FulfillmentRemainingRefundPreviewVO;
import com.foodorder.order.vo.FulfillmentResolutionVO;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import java.util.Set;

import static com.foodorder.order.service.impl.FulfillmentExceptionService.require;

@Service
public class FulfillmentResolutionService {
    static final Set<String> ACTIONS =
            Set.of(
                    "LINK_FULFILLMENT_AFTER_SALE",
                    "REFUND_FULFILLMENT_REMAINING",
                    "RECORD_FULFILLMENT_COMPENSATION");
    private final JdbcTemplate jdbc;
    private final FulfillmentResolutionProperties properties;
    private final FulfillmentResolutionLedger ledger;
    private final AfterSaleService afterSales;
    private final PickupCaseService pickups;
    private final OrderMapper orders;
    private final OrderFulfillmentMapper states;
    private final OrderAfterSaleAccountMapper accounts;
    private final TransactionTemplate transactions;
    private final TransactionTemplate reads;

    public FulfillmentResolutionService(
            JdbcTemplate jdbc,
            FulfillmentResolutionProperties properties,
            FulfillmentResolutionLedger ledger,
            AfterSaleService afterSales,
            PickupCaseService pickups,
            OrderMapper orders,
            OrderFulfillmentMapper states,
            OrderAfterSaleAccountMapper accounts,
            PlatformTransactionManager manager) {
        this.jdbc = jdbc;
        this.properties = properties;
        this.ledger = ledger;
        this.afterSales = afterSales;
        this.pickups = pickups;
        this.orders = orders;
        this.states = states;
        this.accounts = accounts;
        this.transactions = new TransactionTemplate(manager);
        reads = new TransactionTemplate(manager);
        reads.setReadOnly(true);
        reads.setIsolationLevel(
                org.springframework.transaction.TransactionDefinition.ISOLATION_REPEATABLE_READ);
        reads.setPropagationBehavior(
                org.springframework.transaction.TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    FulfillmentRemainingRefundPreviewVO preview(
            Order order, Long actor, FulfillmentResolutionInput input) {
        enabled();
        var account = accounts.lock(order.getId());
        require(account != null, "原独立售后账户不存在");
        requireUnreleased(order.getId());
        require(
                input != null
                        && input.basis() != null
                        && !input.basis().isBlank()
                        && input.basis().length() <= 500,
                "请填写平台退款裁决依据");
        target(order, input, actor, true, true);
        if (account.getActiveAfterSaleId() != null)
            return new FulfillmentRemainingRefundPreviewVO(
                    input.targetType(),
                    input.targetId(),
                    input.expectedVersion(),
                    account.getActiveAfterSaleId(),
                    null,
                    null);
        var plan = afterSales.previewRemaining(order);
        return new FulfillmentRemainingRefundPreviewVO(
                input.targetType(),
                input.targetId(),
                input.expectedVersion(),
                null,
                plan,
                confirmation(actor, input, plan.getPreviewDigest()));
    }

    void handle(
            Order order,
            OrderFulfillment state,
            String role,
            Long actor,
            String action,
            FulfillmentCommand command,
            String digest) {
        enabled();
        var input = command.resolution();
        var account = accounts.lock(order.getId());
        require(account != null || "RECORD_FULFILLMENT_COMPENSATION".equals(action), "原独立售后账户不存在");
        require(
                command.reason() != null
                        && !command.reason().isBlank()
                        && input != null
                        && input.basis() != null
                        && !input.basis().isBlank(),
                "请提供原目标版本及处理依据");
        target(
                order,
                input,
                actor,
                "ADMIN".equals(role),
                "REFUND_FULFILLMENT_REMAINING".equals(action));
        switch (action) {
            case "LINK_FULFILLMENT_AFTER_SALE" -> {
                require(
                        input.afterSaleId() != null
                                && input.compensationAmount() == null
                                && input.previewDigest() == null,
                        "请选择同单原售后，不得混入退款指令或补偿金额");
                ledger.link(
                        order.getId(),
                        input.targetType(),
                        input.targetId(),
                        input.afterSaleId(),
                        "EXPLICIT",
                        role,
                        actor,
                        command.requestNo(),
                        input.basis());
            }
            case "REFUND_FULFILLMENT_REMAINING" -> {
                requireUnreleased(order.getId());
                require(
                        "ADMIN".equals(role)
                                && input.afterSaleId() == null
                                && input.compensationAmount() == null,
                        "仅平台可按已确认方案发起全剩余处置");
                require(
                        !FulfillmentExceptionService.terminal(order.getStatus()),
                        "终态订单只能追加原关联和处理记录");
                var plan = afterSales.previewRemaining(order);
                require(
                        Objects.equals(input.expectedAccountVersion(), plan.getVersion())
                                && Objects.equals(
                                        input.previewDigest(),
                                        confirmation(actor, input, plan.getPreviewDigest())),
                        "原退款方案、操作者或裁决依据已变化，请重新预览");
                Long sale =
                        afterSales.refundRemainingByAdmin(
                                order,
                                actor,
                                command.requestNo(),
                                digest,
                                input.basis(),
                                input.expectedAccountVersion(),
                                plan.getPreviewDigest());
                ledger.link(
                        order.getId(),
                        input.targetType(),
                        input.targetId(),
                        sale,
                        "ADMIN_REMAINING",
                        role,
                        actor,
                        command.requestNo(),
                        input.basis());
            }
            case "RECORD_FULFILLMENT_COMPENSATION" -> {
                require(
                        input.afterSaleId() == null
                                && input.previewDigest() == null
                                && input.compensationAmount() != null
                                && input.compensationAmount().signum() > 0
                                && input.compensationAmount().scale() <= 2
                                && input.compensationAmount()
                                                .compareTo(new java.math.BigDecimal("99999999.99"))
                                        <= 0
                                && Set.of("REQUESTED", "UNDER_REVIEW", "DECLINED", "REFERRED")
                                        .contains(Objects.toString(input.compensationStatus(), ""))
                                && Set.of("UNDETERMINED", "MERCHANT", "PLATFORM")
                                        .contains(Objects.toString(input.borneBy(), "")),
                        "请登记补偿诉求金额、承担方和处理进展；此记录不代表付款");
                require(
                        "ADMIN".equals(role)
                                || "REQUESTED".equals(input.compensationStatus())
                                        && ("USER".equals(role) ? "UNDETERMINED" : "MERCHANT")
                                                .equals(input.borneBy()),
                        "当前身份只能登记补偿诉求或本方方案，处理结论由平台登记");
                jdbc.update(
                        "INSERT INTO order_fulfillment_compensation(order_id,target_type,target_id,request_no,actor_type,actor_id,requested_amount,borne_by,status,basis,created_at_utc) VALUES(?,?,?,?,?,?,?,?,?,?,?)",
                        order.getId(),
                        input.targetType(),
                        input.targetId(),
                        command.requestNo(),
                        role,
                        actor,
                        input.compensationAmount(),
                        input.borneBy(),
                        input.compensationStatus(),
                        input.basis(),
                        ledger.now());
            }
            default -> throw new IllegalArgumentException("Unsupported resolution action");
        }
        String table = table(input.targetType()),
                idColumn =
                        "ISSUE".equals(input.targetType())
                                ? "issue_id"
                                : "PICKUP_CASE".equals(input.targetType()) ? "order_id" : "id";
        require(
                jdbc.update(
                                "UPDATE "
                                        + table
                                        + " SET row_version=row_version+1 WHERE "
                                        + idColumn
                                        + "=? AND order_id=? AND row_version=?",
                                input.targetId(),
                                order.getId(),
                                input.expectedVersion())
                        == 1,
                "原案件版本已变化");
    }

    private void target(
            Order order,
            FulfillmentResolutionInput input,
            Long actor,
            boolean claimed,
            boolean open) {
        require(
                input != null
                        && input.targetId() != null
                        && input.targetId() > 0
                        && input.expectedVersion() != null
                        && input.expectedVersion() >= 0
                        && Set.of("PICKUP_CASE", "ISSUE", "DELAY")
                                .contains(Objects.toString(input.targetType(), "")),
                "履约处置目标参数无效");
        String idColumn =
                "ISSUE".equals(input.targetType())
                        ? "issue_id"
                        : "PICKUP_CASE".equals(input.targetType()) ? "order_id" : "id";
        var rows =
                jdbc.queryForList(
                        "SELECT * FROM "
                                + table(input.targetType())
                                + " WHERE "
                                + idColumn
                                + "=? AND order_id=?",
                        input.targetId(),
                        order.getId());
        require(rows.size() == 1, "处置目标不属于原订单");
        var row = rows.getFirst();
        require(
                Objects.equals(
                        ((Number) row.get("row_version")).longValue(), input.expectedVersion()),
                "原处置目标版本已变化");
        if (claimed)
            require(Objects.equals(row.get("claimed_by"), actor), "请先认领原履约案件；此认领不能冒充原售后认领");
        if (open)
            require(
                    switch (input.targetType()) {
                        case "PICKUP_CASE" -> "MANUAL_REQUIRED".equals(row.get("stage"));
                        case "ISSUE" ->
                                !"RESOLVED".equals(row.get("handling_status"))
                                        && jdbc.queryForObject(
                                                        "SELECT COUNT(*) FROM order_fulfillment_issue WHERE id=? AND order_id=? AND status='OPEN'",
                                                        Integer.class,
                                                        input.targetId(),
                                                        order.getId())
                                                == 1;
                        default -> "ACTIVE".equals(row.get("tracking_status"));
                    },
                    "原目标已结束或尚未进入人工处置");
    }

    private static String table(String type) {
        return switch (type) {
            case "PICKUP_CASE" -> "order_pickup_case";
            case "ISSUE" -> "order_fulfillment_issue_handling";
            case "DELAY" -> "order_fulfillment_delay";
            default -> throw new IllegalArgumentException("Invalid resolution target");
        };
    }

    private String confirmation(Long actor, FulfillmentResolutionInput input, String plan) {
        try {
            var value =
                    Arrays.asList(
                            "FULFILLMENT_REMAINING_V1",
                            actor,
                            input.targetType(),
                            input.targetId(),
                            input.expectedVersion(),
                            input.basis(),
                            plan);
            return HexFormat.of()
                    .formatHex(
                            MessageDigest.getInstance("SHA-256")
                                    .digest(
                                            new ObjectMapper()
                                                    .writeValueAsString(value)
                                                    .getBytes(StandardCharsets.UTF_8)));
        } catch (Exception invalid) {
            throw new IllegalStateException(invalid);
        }
    }

    public int runTimers(int limit) {
        if (!ledger.ready() || !properties.scanEnabled()) return 0;
        int batch = Math.max(1, Math.min(100, limit)), changed = 0;
        jdbc.update(
                """
                INSERT INTO order_fulfillment_resolution_watch(order_id,next_scan_at_utc)
                SELECT c.order_id,? FROM order_pickup_case c WHERE c.stage<>'CLOSED'
                  AND NOT EXISTS(SELECT 1 FROM order_fulfillment_resolution_watch w WHERE w.order_id=c.order_id) ORDER BY c.order_id LIMIT ?
                ON DUPLICATE KEY UPDATE order_id=order_fulfillment_resolution_watch.order_id
                """,
                ledger.now(),
                batch);
        var ids =
                jdbc.queryForList(
                        "SELECT order_id FROM order_fulfillment_resolution_watch WHERE next_scan_at_utc<=? ORDER BY next_scan_at_utc,order_id LIMIT ?",
                        Long.class,
                        ledger.now(),
                        batch);
        for (Long id : ids) {
            try {
                transactions.executeWithoutResult(
                        tx -> {
                            var order = orders.lockById(id);
                            var state = states.lock(id);
                            accounts.lock(id);
                            if (order != null && state != null) pickups.reconcile(order, state);
                            boolean pending =
                                    jdbc.queryForObject(
                                                    "SELECT COUNT(*) FROM order_pickup_case WHERE order_id=? AND stage<>'CLOSED'",
                                                    Integer.class,
                                                    id)
                                            > 0;
                            jdbc.update(
                                    "UPDATE order_fulfillment_resolution_watch SET next_scan_at_utc=?,scan_failures=0 WHERE order_id=?",
                                    pending ? ledger.now().plusMinutes(1) : null,
                                    id);
                        });
                changed++;
            } catch (RuntimeException failure) {
                try {
                    jdbc.update(
                            "UPDATE order_fulfillment_resolution_watch SET next_scan_at_utc=?,scan_failures=scan_failures+1 WHERE order_id=?",
                            ledger.now().plusSeconds(30),
                            id);
                } catch (RuntimeException pending) {
                    org.slf4j.LoggerFactory.getLogger(getClass())
                            .warn("履约售后关联退避待恢复，orderId={}", id);
                }
                org.slf4j.LoggerFactory.getLogger(getClass()).warn("履约售后关联待恢复，orderId={}", id);
            }
        }
        return changed;
    }

    FulfillmentResolutionVO view(Long id) {
        return !ledger.ready() ? null : reads.execute(tx -> ledger.view(id));
    }

    List<String> allowed(Order order, String role, List<String> original) {
        if (!ledger.ready() || !properties.operationsEnabled()) return original;
        if (jdbc.queryForObject(
                        "SELECT (SELECT COUNT(*) FROM order_pickup_case WHERE order_id=?)+(SELECT COUNT(*) FROM order_fulfillment_issue_handling WHERE order_id=?)+(SELECT COUNT(*) FROM order_fulfillment_delay WHERE order_id=?)",
                        Integer.class,
                        order.getId(),
                        order.getId(),
                        order.getId())
                == 0) return original;
        var result = new ArrayList<>(original);
        result.addAll(List.of("LINK_FULFILLMENT_AFTER_SALE", "RECORD_FULFILLMENT_COMPENSATION"));
        if ("ADMIN".equals(role) && !FulfillmentExceptionService.terminal(order.getStatus()))
            result.add("REFUND_FULFILLMENT_REMAINING");
        return List.copyOf(result);
    }

    private void enabled() {
        require(ledger.ready() && properties.operationsEnabled(), "履约售后处置入口尚未开放");
    }

    private void requireUnreleased(Long id) {
        require(
                jdbc.queryForObject(
                                "SELECT COUNT(*) FROM order_settlement_release_authorization WHERE order_id=?",
                                Integer.class,
                                id)
                        == 0,
                "该订单已授权结算释放，请转原后到售后或人工追偿，不能重新占用原资金");
    }
}
