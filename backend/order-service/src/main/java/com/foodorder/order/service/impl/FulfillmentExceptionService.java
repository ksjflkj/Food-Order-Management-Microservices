package com.foodorder.order.service.impl;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.foodorder.common.exception.BusinessException;
import com.foodorder.order.config.FulfillmentExceptionCapabilities;
import com.foodorder.order.config.FulfillmentExceptionProperties;
import com.foodorder.order.config.FulfillmentPromiseProperties;
import com.foodorder.order.dto.FulfillmentCommand;
import com.foodorder.order.entity.Order;
import com.foodorder.order.entity.OrderFulfillment;
import com.foodorder.order.entity.OrderFulfillmentIssue;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.jdbc.core.DataClassRowMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/** 调用写方法前必须已锁原订单、履约；通知只落库，远程派发不占订单事务。 */
@Service
@EnableConfigurationProperties(FulfillmentExceptionProperties.class)
public class FulfillmentExceptionService {
    static final Set<String> ACTIONS =
            Set.of(
                    "CLAIM_EXCEPTION",
                    "RELEASE_EXCEPTION",
                    "TAKEOVER_EXCEPTION",
                    "FOLLOW_UP_EXCEPTION");
    private static final Set<String> ISSUE_TYPES =
            Set.of(
                    "PREPARATION_DELAY",
                    "DELIVERY_DELAY",
                    "UNABLE_TO_DELIVER",
                    "NOT_RECEIVED",
                    "PICKUP_UNCLAIMED",
                    "OTHER");
    private static final ObjectMapper JSON = new ObjectMapper();
    private final JdbcTemplate jdbc;
    private final FulfillmentExceptionProperties properties;
    private final FulfillmentExceptionCapabilities capabilities;
    private final Clock clock;
    private final com.foodorder.order.mapper.OrderMapper orders;
    private final com.foodorder.order.mapper.OrderFulfillmentMapper states;
    private final TransactionTemplate transactions;
    private final FulfillmentResolutionLedger resolutionLedger;

    public FulfillmentExceptionService(
            JdbcTemplate jdbc,
            FulfillmentExceptionProperties properties,
            FulfillmentExceptionCapabilities capabilities,
            Clock clock,
            com.foodorder.order.mapper.OrderMapper orders,
            com.foodorder.order.mapper.OrderFulfillmentMapper states,
            PlatformTransactionManager manager,
            FulfillmentPromiseProperties promises) {
        this(jdbc, properties, capabilities, clock, orders, states, manager, promises, null);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public FulfillmentExceptionService(
            JdbcTemplate jdbc,
            FulfillmentExceptionProperties properties,
            FulfillmentExceptionCapabilities capabilities,
            Clock clock,
            com.foodorder.order.mapper.OrderMapper orders,
            com.foodorder.order.mapper.OrderFulfillmentMapper states,
            PlatformTransactionManager manager,
            FulfillmentPromiseProperties promises,
            FulfillmentResolutionLedger resolutionLedger) {
        this.jdbc = jdbc;
        this.properties = properties;
        this.capabilities = capabilities;
        this.clock = clock;
        this.orders = orders;
        this.states = states;
        this.transactions = new TransactionTemplate(manager);
        this.resolutionLedger = resolutionLedger;
        if (properties.enrollmentEnabled() && !promises.enrollmentEnabled())
            throw new IllegalArgumentException("Exception enrollment requires promise enrollment");
    }

    public boolean ready() {
        return capabilities.ready();
    }

    boolean enrolled(Long orderId) {
        return ready() && policy(orderId) != null;
    }

    void initialize(Order order) {
        if (!properties.enrollmentEnabled()) return;
        if (jdbc.queryForObject(
                        "SELECT COUNT(*) FROM order_fulfillment_agreement WHERE order_id=?",
                        Integer.class,
                        order.getId())
                == 0) return;
        require(
                jdbc.update(
                                """
                INSERT INTO order_fulfillment_delay_policy(order_id,rule_version,reminder_seconds,followup_seconds,max_reminders,platform_owner_id)
                VALUES(?,?,?,?,?,?)
                """,
                                order.getId(),
                                properties.ruleVersion(),
                                properties.reminderInterval().getSeconds(),
                                properties.merchantFollowup().getSeconds(),
                                properties.maxReminders(),
                                properties.platformOwnerId())
                        == 1,
                "延误规则保存失败");
    }

    void afterAction(
            Order order,
            OrderFulfillment state,
            String action,
            Long actorId,
            FulfillmentCommand command,
            Instant actionInstant) {
        if (!enrolled(order.getId())) return;
        if ("ACCEPT".equals(action)) {
            require(
                    jdbc.update(
                                    "UPDATE order_fulfillment_delay_policy SET merchant_receiver_id=? WHERE order_id=? AND merchant_receiver_id IS NULL",
                                    actorId,
                                    order.getId())
                            == 1,
                    "原接单通知身份保存失败");
            var promise = promise(order.getId());
            notice(
                    order,
                    "PROMISE",
                    order.getId(),
                    "PROMISE_ACCEPTED",
                    1,
                    "USER",
                    order.getUserId(),
                    "商家已确认履约时间",
                    "承诺出餐："
                            + display(promise.promisedReadyAtUtc())
                            + (promise.promisedDeliveryAtUtc() == null
                                    ? ""
                                    : "；承诺送达：" + display(promise.promisedDeliveryAtUtc()))
                            + "。可在订单中查看原承诺。");
        }
        if ("UPDATE_ESTIMATE".equals(action)) {
            var estimate =
                    jdbc.queryForMap(
                            "SELECT estimate_version,ready_at_utc,delivery_at_utc FROM order_fulfillment_estimate WHERE order_id=?",
                            order.getId());
            long version = ((Number) estimate.get("estimate_version")).longValue();
            notice(
                    order,
                    "ESTIMATE",
                    version,
                    "ESTIMATE_UPDATED",
                    1,
                    "USER",
                    order.getUserId(),
                    "商家更新了预计时间",
                    "当前预计出餐："
                            + display(utc(command.estimatedReadyAt()))
                            + (command.estimatedDeliveryAt() == null
                                    ? ""
                                    : "；预计送达：" + display(utc(command.estimatedDeliveryAt())))
                            + "。原承诺保持不变，可在订单中查看调整记录。");
        }
        if ("READY".equals(action) || "DELIVER".equals(action)) {
            String column =
                    "READY".equals(action) ? "actual_ready_at_utc" : "actual_delivered_at_utc";
            // 使用协调器捕获的原动作瞬间，避免跨实例时区或夏令时重复小时造成二次解释。
            LocalDateTime actual =
                    LocalDateTime.ofInstant(
                            actionInstant.truncatedTo(ChronoUnit.MICROS), ZoneOffset.UTC);
            // 只在原动作事务内保存一次，后续扫描不能用秒级旧列覆盖真实小数秒。
            require(
                    jdbc.update(
                                    "UPDATE order_fulfillment_delay_policy SET "
                                            + column
                                            + "=? WHERE order_id=? AND "
                                            + column
                                            + " IS NULL",
                                    actual,
                                    order.getId())
                            == 1,
                    "实际履约时间保存失败");
        }
        reconcile(order, state);
    }

    /** 扫描和实际履约动作共用此判断，漏过扫描的迟到也保留原身份。 */
    void reconcile(Order order, OrderFulfillment state) {
        if (!ready()) return;
        var rules = policy(order.getId());
        if (rules == null) return;
        var promise = promise(order.getId());
        if (promise == null) return;
        LocalDateTime now = now();
        boolean terminal = terminal(order.getStatus());
        for (String phase : List.of("PREPARATION", "DELIVERY")) {
            LocalDateTime due =
                    "PREPARATION".equals(phase)
                            ? promise.promisedReadyAtUtc()
                            : promise.promisedDeliveryAtUtc();
            if (due == null) continue;
            LocalDateTime local =
                    "PREPARATION".equals(phase) ? order.getReadyTime() : state.getDeliveredTime();
            LocalDateTime actual =
                    "PREPARATION".equals(phase)
                            ? rules.actualReadyAtUtc()
                            : rules.actualDeliveredAtUtc();
            // 旧列没有写入时区和微秒，只能确认阶段已结束，不能据此补造迟到或结束 UTC。
            boolean finished = actual != null || local != null;
            var rows =
                    jdbc.query(
                            "SELECT * FROM order_fulfillment_delay WHERE order_id=? AND phase=? AND promise_request_no=?",
                            new DataClassRowMapper<>(DelayRow.class),
                            order.getId(),
                            phase,
                            promise.requestNo());
            DelayRow delay = rows.isEmpty() ? null : rows.getFirst();
            if (delay == null
                    && (actual != null
                            ? actual.isAfter(due)
                            : !finished && !terminal && now.isAfter(due))) {
                jdbc.update(
                        """
                        INSERT INTO order_fulfillment_delay(order_id,phase,promise_request_no,original_due_at_utc,detected_at_utc,ended_at_utc,
                          tracking_status,handling_status,responsible_id,next_followup_at_utc,next_reminder_at_utc)
                        VALUES(?,?,?,?,?,?,?, ?,?,?,?)
                        """,
                        order.getId(),
                        phase,
                        promise.requestNo(),
                        due,
                        now,
                        actual,
                        actual == null ? "ACTIVE" : "ENDED",
                        actual == null ? "MERCHANT" : "DONE",
                        order.getMerchantId(),
                        actual == null ? due.plusSeconds(rules.followupSeconds()) : null,
                        actual == null && rules.maxReminders() > 1
                                ? due.plusSeconds(rules.reminderSeconds())
                                : null);
                delay = findDelay(order.getId(), phase);
                if (actual == null) {
                    notice(
                            order,
                            "DELAY",
                            delay.id(),
                            "DELAY_DETECTED",
                            1,
                            "USER",
                            order.getUserId(),
                            "订单履约出现延误",
                            "原" + phaseLabel(phase) + "承诺已超过，商家需要跟进。原承诺和最新预计可在订单中查看。");
                    notice(
                            order,
                            "DELAY",
                            delay.id(),
                            "DELAY_REMINDER",
                            1,
                            "MERCHANT",
                            rules.merchantReceiverId(),
                            "履约延误待跟进",
                            "订单原" + phaseLabel(phase) + "承诺已超过，请登记联系进展和下一次跟进时间。");
                }
            }
            if (delay == null) continue;
            if (finished || terminal) {
                if ("ACTIVE".equals(delay.trackingStatus())) {
                    jdbc.update(
                            "UPDATE order_fulfillment_delay SET tracking_status=?,ended_at_utc=?,handling_status='DONE',next_followup_at_utc=NULL,next_reminder_at_utc=NULL,row_version=row_version+1 WHERE id=?",
                            finished ? "ENDED" : "STOPPED",
                            actual,
                            delay.id());
                }
                invalidateDelayNotices(delay.id());
                continue;
            }
            if (delay.escalatedAtUtc() == null && !now.isBefore(delay.nextFollowupAtUtc())) {
                jdbc.update(
                        """
                        UPDATE order_fulfillment_delay SET handling_status='PLATFORM',responsible_id=?,escalated_at_utc=?,
                          next_followup_at_utc=?,next_reminder_at_utc=NULL,row_version=row_version+1 WHERE id=?
                        """,
                        rules.platformOwnerId(),
                        now,
                        now.plusSeconds(rules.followupSeconds()),
                        delay.id());
                notice(
                        order,
                        "DELAY",
                        delay.id(),
                        "DELAY_ESCALATED",
                        1,
                        "ADMIN",
                        rules.platformOwnerId(),
                        "履约延误已转平台跟进",
                        "商家未在原规则期限内完成跟进，请认领订单异常待办。升级本身不形成退款或赔偿结论。");
            } else if (delay.escalatedAtUtc() == null
                    && "MERCHANT".equals(delay.handlingStatus())
                    && delay.nextReminderAtUtc() != null
                    && !now.isBefore(delay.nextReminderAtUtc())
                    && delay.reminderSequence() < rules.maxReminders()) {
                int sequence = delay.reminderSequence() + 1;
                notice(
                        order,
                        "DELAY",
                        delay.id(),
                        "DELAY_REMINDER",
                        sequence,
                        "MERCHANT",
                        rules.merchantReceiverId(),
                        "履约延误仍待跟进",
                        "请查看原承诺、最新预计及用户诉求，登记实际联系结果。");
                jdbc.update(
                        "UPDATE order_fulfillment_delay SET reminder_sequence=?,next_reminder_at_utc=?,row_version=row_version+1 WHERE id=?",
                        sequence,
                        sequence < rules.maxReminders()
                                ? now.plusSeconds(rules.reminderSeconds())
                                : null,
                        delay.id());
            }
        }
        LocalDateTime next = null;
        if (!terminal) {
            if (order.getReadyTime() == null && !now.isAfter(promise.promisedReadyAtUtc()))
                next = promise.promisedReadyAtUtc().plusNanos(1000);
            if (state.getDeliveredTime() == null
                    && promise.promisedDeliveryAtUtc() != null
                    && !now.isAfter(promise.promisedDeliveryAtUtc()))
                next = min(next, promise.promisedDeliveryAtUtc().plusNanos(1000));
            for (var delay : delays(order.getId()))
                if ("ACTIVE".equals(delay.trackingStatus())) {
                    if (delay.escalatedAtUtc() == null) {
                        next = min(next, delay.nextFollowupAtUtc());
                        next = min(next, delay.nextReminderAtUtc());
                    } else next = min(next, now.plusMinutes(1));
                }
        }
        jdbc.update(
                "UPDATE order_fulfillment_delay_policy SET next_scan_at_utc=?,scan_failures=0 WHERE order_id=?",
                next,
                order.getId());
    }

    public int runTimers(int limit) {
        if (!ready() || !properties.scanEnabled()) return 0;
        LocalDateTime scanTime = now();
        int changed = 0;
        var due =
                jdbc.queryForList(
                        "SELECT order_id FROM order_fulfillment_delay_policy WHERE next_scan_at_utc<=? ORDER BY next_scan_at_utc,order_id LIMIT ?",
                        Long.class,
                        scanTime,
                        Math.max(1, Math.min(100, limit)));
        for (Long id : due) {
            try {
                Boolean applied =
                        transactions.execute(
                                tx -> {
                                    var order = orders.lockById(id);
                                    var state = states.lock(id);
                                    var rules = policy(id);
                                    if (order == null
                                            || state == null
                                            || rules == null
                                            || rules.nextScanAtUtc() == null
                                            || rules.nextScanAtUtc().isAfter(scanTime))
                                        return false;
                                    reconcile(order, state);
                                    return true;
                                });
                if (Boolean.TRUE.equals(applied)) changed++;
            } catch (RuntimeException failure) {
                try {
                    jdbc.update(
                            "UPDATE order_fulfillment_delay_policy SET next_scan_at_utc=?,scan_failures=LEAST(scan_failures+1,100) WHERE order_id=? AND next_scan_at_utc<=?",
                            scanTime.plusSeconds(30),
                            id,
                            scanTime);
                } catch (RuntimeException pending) {
                    org.slf4j.LoggerFactory.getLogger(getClass()).warn("履约延误退避待恢复，orderId={}", id);
                }
                org.slf4j.LoggerFactory.getLogger(getClass())
                        .warn(
                                "履约延误扫描失败，orderId={}, error={}",
                                id,
                                failure.getClass().getSimpleName());
            }
        }
        return changed;
    }

    void assertCanReport(Long orderId) {
        require(
                !capabilities.releaseReady()
                        || jdbc.queryForObject(
                                        "SELECT COUNT(*) FROM order_settlement_release_authorization WHERE order_id=?",
                                        Integer.class,
                                        orderId)
                                == 0,
                "原结算释放已授权，请转原后到售后或人工追偿渠道");
    }

    void reported(Order order, OrderFulfillmentIssue issue, FulfillmentCommand command) {
        var input = command.exception();
        if (!enrolled(order.getId())) {
            require(input == null, "该订单未纳入结构化异常规则");
            return;
        }
        require(
                input != null
                        && input.issueType() != null
                        && ISSUE_TYPES.contains(input.issueType()),
                "请选择明确的履约问题类型");
        require(
                input.targetType() == null
                        && input.targetId() == null
                        && input.expectedVersion() == null
                        && input.nextFollowupAt() == null
                        && input.resultCode() == null
                        && input.liabilityType() == null
                        && input.responsibilityBasis() == null,
                "上报问题参数无效");
        if (input.relatedDelayId() != null)
            require(
                    delay(input.relatedDelayId()) != null
                            && Objects.equals(
                                    delay(input.relatedDelayId()).orderId(), order.getId()),
                    "关联延误不属于该订单");
        var rules = policy(order.getId());
        jdbc.update(
                "INSERT INTO order_fulfillment_issue_handling(issue_id,order_id,issue_type,related_delay_id,next_followup_at_utc) VALUES(?,?,?,?,?)",
                issue.getId(),
                order.getId(),
                input.issueType(),
                input.relatedDelayId(),
                now().plusSeconds(rules.followupSeconds()));
        notice(
                order,
                "ISSUE",
                issue.getId(),
                "ISSUE_OPENED",
                1,
                "ADMIN",
                rules.platformOwnerId(),
                "履约争议待处理",
                "订单新增阻断争议，请认领并核查原承诺、实际履约和双方证据。");
    }

    void resolving(
            Order order, OrderFulfillmentIssue issue, Long actorId, FulfillmentCommand command) {
        var row = issue(issue.getId());
        if (row == null) {
            require(command.exception() == null, "历史问题没有新处理版本");
            return;
        }
        var input = command.exception();
        require(
                input != null
                        && "ISSUE".equals(input.targetType())
                        && Objects.equals(input.targetId(), issue.getId())
                        && Objects.equals(input.expectedVersion(), row.rowVersion()),
                "问题处理版本已变化，请刷新后重试");
        require(Objects.equals(row.claimedBy(), actorId), "请先认领该履约争议");
        require(
                input.nextFollowupAt() == null
                        && input.issueType() == null
                        && input.relatedDelayId() == null,
                "解决问题不能变更原分类或跟进期限");
        require(
                input.resultCode() != null
                        && Set.of(
                                        "FACT_CONFIRMED",
                                        "NO_FURTHER_ACTION",
                                        "OTHER",
                                        "REFUND_COMPLETED")
                                .contains(input.resultCode())
                        && input.liabilityType() != null
                        && Set.of("MERCHANT", "USER", "PLATFORM", "UNKNOWN")
                                .contains(input.liabilityType())
                        && input.responsibilityBasis() != null
                        && !input.responsibilityBasis().isBlank(),
                "请填写处理结果、责任结论及依据；退款仍需关联原售后处理");
        if ("REFUND_COMPLETED".equals(input.resultCode()))
            require(
                    resolutionLedger != null
                            && resolutionLedger.linksSettled(order.getId(), "ISSUE", issue.getId()),
                    "原关联售后退款或资源处理尚未完成，不能记为退款已完成");
        jdbc.update(
                "UPDATE order_fulfillment_issue_handling SET handling_status='RESOLVED',row_version=row_version+1,next_followup_at_utc=NULL,result_code=?,liability_type=?,responsibility_basis=? WHERE issue_id=?",
                input.resultCode(),
                input.liabilityType(),
                input.responsibilityBasis().trim(),
                issue.getId());
        followup(
                order.getId(),
                "ISSUE",
                issue.getId(),
                "RESOLVE_ISSUE",
                "ADMIN",
                actorId,
                command,
                null);
        notice(
                order,
                "ISSUE",
                issue.getId(),
                "ISSUE_RESOLVED",
                1,
                "USER",
                order.getUserId(),
                "履约争议已处理",
                "平台已登记处理结果和依据，请在订单历史查看。处理记录不代表退款已经到账。");
    }

    void handle(Order order, String role, Long actorId, String action, FulfillmentCommand command) {
        require(ready(), "履约异常能力尚未迁移");
        var input = command.exception();
        require(
                input != null
                        && input.targetType() != null
                        && Set.of("DELAY", "ISSUE").contains(input.targetType())
                        && input.targetId() != null
                        && input.expectedVersion() != null,
                "请提供异常目标及处理版本");
        require(
                input.issueType() == null
                        && input.relatedDelayId() == null
                        && input.resultCode() == null
                        && input.liabilityType() == null
                        && input.responsibilityBasis() == null,
                "跟进操作不能改写问题分类或裁决结论");
        require(command.reason() != null && !command.reason().isBlank(), "请填写跟进或接管依据");
        Long claimed;
        long version;
        boolean done;
        boolean platform;
        if ("DELAY".equals(input.targetType())) {
            var row = delay(input.targetId());
            require(row != null && Objects.equals(order.getId(), row.orderId()), "延误不属于该订单");
            claimed = row.claimedBy();
            version = row.rowVersion();
            done = !"ACTIVE".equals(row.trackingStatus());
            platform = row.escalatedAtUtc() != null;
        } else {
            var row = issue(input.targetId());
            require(row != null && Objects.equals(order.getId(), row.orderId()), "问题不属于该订单");
            claimed = row.claimedBy();
            version = row.rowVersion();
            done = "RESOLVED".equals(row.handlingStatus());
            platform = true;
        }
        require(input.expectedVersion() == version, "异常处理版本已变化，请刷新后重试");
        String table =
                "DELAY".equals(input.targetType())
                        ? "order_fulfillment_delay"
                        : "order_fulfillment_issue_handling";
        String key = "DELAY".equals(input.targetType()) ? "id" : "issue_id";
        LocalDateTime next = null;
        if ("FOLLOW_UP_EXCEPTION".equals(action)) {
            require("MERCHANT".equals(role) || "ADMIN".equals(role), "无权跟进异常");
            if (!done && "ADMIN".equals(role)) require(Objects.equals(claimed, actorId), "请先认领该异常");
            if (!done && !("MERCHANT".equals(role) && platform)) {
                next = utc(input.nextFollowupAt());
                var rules = policy(order.getId());
                require(
                        next != null
                                && next.isAfter(now())
                                && !next.isAfter(now().plusSeconds(rules.followupSeconds())),
                        "下一跟进时间应在原规则允许的未来范围内");
                String stopReminder =
                        "DELAY".equals(input.targetType()) ? ",next_reminder_at_utc=NULL" : "";
                jdbc.update(
                        "UPDATE "
                                + table
                                + " SET handling_status='FOLLOWING',next_followup_at_utc=?,row_version=row_version+1"
                                + stopReminder
                                + " WHERE "
                                + key
                                + "=?",
                        next,
                        input.targetId());
            } else {
                require(input.nextFollowupAt() == null, "已转平台或已结束的异常仅可追加跟进记录");
                jdbc.update(
                        "UPDATE " + table + " SET row_version=row_version+1 WHERE " + key + "=?",
                        input.targetId());
            }
        } else {
            require("ADMIN".equals(role) && !done && platform, "仅管理员可认领平台待办");
            require(input.nextFollowupAt() == null, "认领操作不能改写跟进期限");
            if ("CLAIM_EXCEPTION".equals(action)) require(claimed == null, "该异常已被认领");
            else if ("RELEASE_EXCEPTION".equals(action))
                require(Objects.equals(claimed, actorId), "只能释放本人认领");
            else require(claimed != null && !Objects.equals(claimed, actorId), "仅可有原因地接管他人认领");
            jdbc.update(
                    "UPDATE "
                            + table
                            + " SET claimed_by=?,row_version=row_version+1 WHERE "
                            + key
                            + "=?",
                    "RELEASE_EXCEPTION".equals(action) ? null : actorId,
                    input.targetId());
        }
        if ("DELAY".equals(input.targetType()))
            jdbc.update(
                    "UPDATE order_fulfillment_delay SET last_note=? WHERE id=?",
                    command.reason().trim(),
                    input.targetId());
        followup(
                order.getId(),
                input.targetType(),
                input.targetId(),
                action,
                role,
                actorId,
                command,
                next);
    }

    private void followup(
            Long orderId,
            String target,
            Long id,
            String action,
            String role,
            Long actorId,
            FulfillmentCommand command,
            LocalDateTime next) {
        jdbc.update(
                "INSERT INTO order_fulfillment_followup(order_id,target_type,target_id,request_no,action,actor_type,actor_id,reason,next_followup_at_utc,created_at_utc) VALUES(?,?,?,?,?,?,?,?,?,?)",
                orderId,
                target,
                id,
                command.requestNo(),
                action,
                role,
                actorId,
                command.reason().trim(),
                next,
                now());
    }

    void notice(
            Order order,
            String target,
            Long id,
            String phase,
            int sequence,
            String role,
            Long receiver,
            String title,
            String content) {
        require(receiver != null && receiver > 0, "原通知接收身份尚未确认");
        String key =
                "fulfillment:"
                        + order.getId()
                        + ":"
                        + target
                        + ":"
                        + id
                        + ":"
                        + phase
                        + ":"
                        + sequence
                        + ":"
                        + role
                        + ":"
                        + receiver;
        try {
            jdbc.update(
                    """
                    INSERT INTO order_fulfillment_notice(order_id,target_type,target_id,phase,sequence_no,receiver_type,receiver_id,merchant_id,business_key,payload_json,next_retry_at_utc,created_at_utc)
                    VALUES(?,?,?,?,?,?,?,?,?,?,?,?)
                    """,
                    order.getId(),
                    target,
                    id,
                    phase,
                    sequence,
                    role,
                    receiver,
                    order.getMerchantId(),
                    key,
                    JSON.writeValueAsString(new NoticePayload(title, content)),
                    now(),
                    now());
        } catch (JsonProcessingException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private void invalidateDelayNotices(Long id) {
        jdbc.update(
                "UPDATE order_fulfillment_notice SET status='INVALID',claim_token=NULL,claim_until_utc=NULL WHERE target_type='DELAY' AND target_id=? AND status IN ('PENDING','PROCESSING')",
                id);
    }

    boolean completionAllowed(Long orderId) {
        return !ready()
                || jdbc.queryForObject(
                                "SELECT COUNT(*) FROM order_fulfillment_issue_handling WHERE order_id=? AND handling_status<>'RESOLVED'",
                                Integer.class,
                                orderId)
                        == 0;
    }

    List<String> allowed(Order order, String role, List<String> original) {
        if (!ready() || !Set.of("MERCHANT", "ADMIN").contains(role)) return original;
        int total =
                jdbc.queryForObject(
                        "SELECT (SELECT COUNT(*) FROM order_fulfillment_delay WHERE order_id=?)+(SELECT COUNT(*) FROM order_fulfillment_issue_handling WHERE order_id=?)",
                        Integer.class,
                        order.getId(),
                        order.getId());
        if (total == 0) return original;
        var result = new ArrayList<>(original);
        result.add("FOLLOW_UP_EXCEPTION");
        int pending =
                jdbc.queryForObject(
                        "SELECT (SELECT COUNT(*) FROM order_fulfillment_delay WHERE order_id=? AND tracking_status='ACTIVE' AND escalated_at_utc IS NOT NULL)+(SELECT COUNT(*) FROM order_fulfillment_issue_handling WHERE order_id=? AND handling_status<>'RESOLVED')",
                        Integer.class,
                        order.getId(),
                        order.getId());
        if ("ADMIN".equals(role) && pending > 0)
            result.addAll(List.of("CLAIM_EXCEPTION", "RELEASE_EXCEPTION", "TAKEOVER_EXCEPTION"));
        return List.copyOf(result);
    }

    com.foodorder.order.vo.FulfillmentExceptionHistoryVO history(
            Order order, String role, Long actorId) {
        if (!ready()) return null;
        var mapper = FulfillmentExceptionVoMapper.INSTANCE;
        var handling =
                jdbc.query(
                        "SELECT * FROM order_fulfillment_issue_handling WHERE order_id=? ORDER BY issue_id DESC LIMIT 100",
                        new DataClassRowMapper<>(IssueRow.class),
                        order.getId());
        var logs =
                jdbc.query(
                        "SELECT * FROM order_fulfillment_followup WHERE order_id=? ORDER BY id DESC LIMIT 100",
                        new DataClassRowMapper<>(FollowupRow.class),
                        order.getId());
        var notices =
                "ADMIN".equals(role)
                        ? jdbc.query(
                                "SELECT * FROM order_fulfillment_notice WHERE order_id=? ORDER BY id DESC LIMIT 100",
                                new DataClassRowMapper<>(
                                        FulfillmentNoticeDispatcher.NoticeRow.class),
                                order.getId())
                        : jdbc.query(
                                "SELECT * FROM order_fulfillment_notice WHERE order_id=? AND receiver_type=? AND receiver_id=? ORDER BY id DESC LIMIT 100",
                                new DataClassRowMapper<>(
                                        FulfillmentNoticeDispatcher.NoticeRow.class),
                                order.getId(),
                                role,
                                actorId);
        return new com.foodorder.order.vo.FulfillmentExceptionHistoryVO(
                delays(order.getId()).stream().map(mapper::delay).toList(),
                handling.stream().map(mapper::issue).toList(),
                logs.stream().map(mapper::followup).toList(),
                notices.stream().map(mapper::notice).toList());
    }

    PolicyRow policy(Long id) {
        return first(
                "SELECT * FROM order_fulfillment_delay_policy WHERE order_id=?",
                PolicyRow.class,
                id);
    }

    DelayRow delay(Long id) {
        return ready()
                ? first("SELECT * FROM order_fulfillment_delay WHERE id=?", DelayRow.class, id)
                : null;
    }

    private DelayRow findDelay(Long orderId, String phase) {
        return first(
                "SELECT * FROM order_fulfillment_delay WHERE order_id=? AND phase=?",
                DelayRow.class,
                orderId,
                phase);
    }

    List<DelayRow> delays(Long id) {
        return ready()
                ? jdbc.query(
                        "SELECT * FROM order_fulfillment_delay WHERE order_id=? ORDER BY id LIMIT 100",
                        new DataClassRowMapper<>(DelayRow.class),
                        id)
                : List.of();
    }

    IssueRow issue(Long id) {
        return ready()
                ? first(
                        "SELECT * FROM order_fulfillment_issue_handling WHERE issue_id=?",
                        IssueRow.class,
                        id)
                : null;
    }

    private PromiseRow promise(Long id) {
        return first(
                "SELECT request_no,promised_ready_at_utc,promised_delivery_at_utc FROM order_fulfillment_promise WHERE order_id=?",
                PromiseRow.class,
                id);
    }

    private <T> T first(String sql, Class<T> type, Object... args) {
        var rows = jdbc.query(sql, new DataClassRowMapper<>(type), args);
        return rows.isEmpty() ? null : rows.getFirst();
    }

    LocalDateTime now() {
        return LocalDateTime.ofInstant(
                clock.instant().truncatedTo(ChronoUnit.MICROS), ZoneOffset.UTC);
    }

    static LocalDateTime utc(OffsetDateTime value) {
        require(value == null || value.getNano() % 1000 == 0, "时间最多支持微秒精度");
        return value == null ? null : LocalDateTime.ofInstant(value.toInstant(), ZoneOffset.UTC);
    }

    static boolean terminal(String status) {
        return Set.of("COMPLETED", "RECEIVED", "CANCELLED", "REFUNDED").contains(status);
    }

    private static LocalDateTime min(LocalDateTime left, LocalDateTime right) {
        return right == null ? left : left == null || right.isBefore(left) ? right : left;
    }

    private static String display(LocalDateTime value) {
        return DateTimeFormatter.ofPattern("MM月dd日 HH:mm")
                .format(
                        value.atOffset(ZoneOffset.UTC)
                                .atZoneSameInstant(ZoneId.of("Asia/Shanghai")));
    }

    private static String phaseLabel(String phase) {
        return "PREPARATION".equals(phase) ? "出餐" : "送达";
    }

    static void require(boolean condition, String message) {
        if (!condition) throw new BusinessException(409, message);
    }

    record PolicyRow(
            Long orderId,
            String ruleVersion,
            Long reminderSeconds,
            Long followupSeconds,
            Integer maxReminders,
            Long platformOwnerId,
            Long merchantReceiverId,
            LocalDateTime nextScanAtUtc,
            Integer scanFailures,
            LocalDateTime actualReadyAtUtc,
            LocalDateTime actualDeliveredAtUtc) {}

    record PromiseRow(
            String requestNo,
            LocalDateTime promisedReadyAtUtc,
            LocalDateTime promisedDeliveryAtUtc) {}

    record DelayRow(
            Long id,
            Long orderId,
            String phase,
            String promiseRequestNo,
            LocalDateTime originalDueAtUtc,
            LocalDateTime detectedAtUtc,
            LocalDateTime endedAtUtc,
            String trackingStatus,
            String handlingStatus,
            Long rowVersion,
            Long claimedBy,
            Long responsibleId,
            LocalDateTime nextFollowupAtUtc,
            Integer reminderSequence,
            LocalDateTime nextReminderAtUtc,
            LocalDateTime escalatedAtUtc,
            String lastNote) {}

    record IssueRow(
            Long issueId,
            Long orderId,
            String issueType,
            Long relatedDelayId,
            Long rowVersion,
            String handlingStatus,
            Long claimedBy,
            LocalDateTime nextFollowupAtUtc,
            String resultCode,
            String liabilityType,
            String responsibilityBasis) {}

    record NoticePayload(String title, String content) {}

    record FollowupRow(
            Long id,
            Long orderId,
            String targetType,
            Long targetId,
            String requestNo,
            String action,
            String actorType,
            Long actorId,
            String reason,
            LocalDateTime nextFollowupAtUtc,
            LocalDateTime createdAtUtc) {}
}
