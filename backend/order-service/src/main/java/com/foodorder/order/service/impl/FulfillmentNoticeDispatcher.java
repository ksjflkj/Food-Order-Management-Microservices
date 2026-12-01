package com.foodorder.order.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.foodorder.common.result.OutcomeStatus;
import com.foodorder.order.client.MerchantInternalClient;
import com.foodorder.order.client.NotificationInternalClient;
import com.foodorder.order.client.dto.NotificationCreateDTO;
import com.foodorder.order.config.FulfillmentExceptionProperties;
import com.foodorder.order.entity.Order;
import com.foodorder.order.entity.OrderFulfillment;
import com.foodorder.order.mapper.OrderFulfillmentMapper;
import com.foodorder.order.mapper.OrderMapper;
import org.springframework.jdbc.core.DataClassRowMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/** 领取和确认使用原订单锁及令牌；权限核验和远程通知都在事务外。 */
@Service
public class FulfillmentNoticeDispatcher {
    private static final ObjectMapper JSON = new ObjectMapper();
    private final JdbcTemplate jdbc;
    private final OrderMapper orders;
    private final OrderFulfillmentMapper states;
    private final NotificationInternalClient notifications;
    private final MerchantInternalClient merchants;
    private final FulfillmentExceptionService exceptions;
    private final FulfillmentExceptionProperties properties;
    private final Clock clock;
    private final TransactionTemplate transactions;
    private final PickupCaseService pickups;

    public FulfillmentNoticeDispatcher(
            JdbcTemplate jdbc,
            OrderMapper orders,
            OrderFulfillmentMapper states,
            NotificationInternalClient notifications,
            MerchantInternalClient merchants,
            FulfillmentExceptionService exceptions,
            FulfillmentExceptionProperties properties,
            Clock clock,
            PlatformTransactionManager manager) {
        this(
                jdbc,
                orders,
                states,
                notifications,
                merchants,
                exceptions,
                properties,
                clock,
                manager,
                null);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public FulfillmentNoticeDispatcher(
            JdbcTemplate jdbc,
            OrderMapper orders,
            OrderFulfillmentMapper states,
            NotificationInternalClient notifications,
            MerchantInternalClient merchants,
            FulfillmentExceptionService exceptions,
            FulfillmentExceptionProperties properties,
            Clock clock,
            PlatformTransactionManager manager,
            PickupCaseService pickups) {
        this.jdbc = jdbc;
        this.orders = orders;
        this.states = states;
        this.notifications = notifications;
        this.merchants = merchants;
        this.exceptions = exceptions;
        this.properties = properties;
        this.clock = clock;
        this.transactions = new TransactionTemplate(manager);
        this.pickups = pickups;
    }

    public int dispatch(int limit) {
        if (!exceptions.ready() || !properties.dispatchEnabled()) return 0;
        int batch = Math.max(1, Math.min(100, limit));
        int sent = 0;
        LocalDateTime now = exceptions.now();
        var ids =
                jdbc.queryForList(
                        """
                SELECT id FROM (
                  (SELECT id,next_retry_at_utc AS due FROM order_fulfillment_notice WHERE status='PENDING' AND next_retry_at_utc<=? ORDER BY next_retry_at_utc,id LIMIT ?)
                  UNION ALL
                  (SELECT id,claim_until_utc AS due FROM order_fulfillment_notice WHERE status='PROCESSING' AND claim_until_utc<=? ORDER BY claim_until_utc,id LIMIT ?)
                ) n ORDER BY due,id LIMIT ?
                """,
                        Long.class,
                        now,
                        batch,
                        now,
                        batch,
                        batch);
        for (Long id : ids) {
            Claim claim = null;
            try {
                claim = claim(id);
                if (claim == null) continue;
                var row = claim.row();
                if ("MERCHANT".equals(row.receiverType())) {
                    var permission = merchants.listActiveMerchantIds(row.receiverId());
                    if (permission == null
                            || permission.getCode() != 200
                            || permission.getData() == null
                            || permission.getOutcome() != null
                                    && permission.getOutcome() != OutcomeStatus.SUCCESS)
                        throw new IllegalStateException("Merchant recipient unverified");
                    if (!permission.getData().contains(row.merchantId())) {
                        invalidate(id, claim.token());
                        continue;
                    }
                }
                if (!live(claim)) continue;
                var payload =
                        JSON.readValue(
                                row.payloadJson(), FulfillmentExceptionService.NoticePayload.class);
                var command = new NotificationCreateDTO();
                command.setReceiverType(row.receiverType());
                command.setReceiverId(row.receiverId());
                command.setCategory("ORDER");
                command.setBizType("ORDER");
                command.setBizId(row.orderId());
                command.setRequestNo(row.businessKey());
                command.setTitle(payload.title());
                command.setContent(payload.content());
                command.setLevel("INFO");
                var response = notifications.create(command);
                if (response == null
                        || response.getCode() != 200
                        || response.getData() == null
                        || response.getOutcome() != null
                                && response.getOutcome() != OutcomeStatus.SUCCESS)
                    throw new IllegalStateException("Notification unconfirmed");
                var fact = JSON.valueToTree(response.getData());
                if (!fact.hasNonNull("createTime"))
                    throw new IllegalStateException("Notification persistence timestamp missing");
                LocalDateTime persisted;
                try {
                    persisted =
                            LocalDateTime.ofInstant(
                                    OffsetDateTime.parse(fact.get("createTime").asText())
                                            .toInstant(),
                                    ZoneOffset.UTC);
                } catch (java.time.format.DateTimeParseException localTime) {
                    persisted =
                            LocalDateTime.ofInstant(
                                    LocalDateTime.parse(fact.get("createTime").asText())
                                            .atZone(clock.getZone())
                                            .toInstant(),
                                    ZoneOffset.UTC);
                }
                if (confirm(id, claim.token(), persisted)) sent++;
            } catch (Exception failure) {
                if (claim != null) {
                    try {
                        jdbc.update(
                                """
                                UPDATE order_fulfillment_notice SET status='PENDING',claim_token=NULL,claim_until_utc=NULL,
                                  retry_count=retry_count+1,next_retry_at_utc=?,last_error=?
                                WHERE id=? AND status='PROCESSING' AND claim_token=? AND claim_until_utc>?
                                """,
                                exceptions
                                        .now()
                                        .plusSeconds(
                                                Math.min(
                                                        300,
                                                        5L
                                                                * (1
                                                                        + Math.min(
                                                                                claim.row()
                                                                                        .retryCount(),
                                                                                59)))),
                                failure.getClass().getSimpleName(),
                                id,
                                claim.token(),
                                exceptions.now());
                    } catch (RuntimeException pending) {
                        org.slf4j.LoggerFactory.getLogger(getClass())
                                .warn("履约通知恢复记录待重试，noticeId={}", id);
                    }
                }
                org.slf4j.LoggerFactory.getLogger(getClass())
                        .warn(
                                "履约通知待重试，noticeId={}, error={}",
                                id,
                                failure.getClass().getSimpleName());
            }
        }
        return sent;
    }

    Claim claim(Long id) {
        var prior = find(id);
        if (prior == null) return null;
        return transactions.execute(
                tx -> {
                    var order = orders.lockById(prior.orderId());
                    var state = states.lock(prior.orderId());
                    var row = find(id);
                    if (row == null
                            || !("PENDING".equals(row.status())
                                            && !row.nextRetryAtUtc().isAfter(exceptions.now())
                                    || "PROCESSING".equals(row.status())
                                            && row.claimUntilUtc() != null
                                            && !row.claimUntilUtc().isAfter(exceptions.now())))
                        return null;
                    if (!valid(row, order, state)) {
                        invalidate(id, null);
                        return null;
                    }
                    String token = UUID.randomUUID().toString();
                    int saved =
                            jdbc.update(
                                    """
                    UPDATE order_fulfillment_notice SET status='PROCESSING',claim_token=?,claim_until_utc=?
                    WHERE id=? AND ((status='PENDING' AND next_retry_at_utc<=?) OR (status='PROCESSING' AND claim_until_utc<=?))
                    """,
                                    token,
                                    exceptions.now().plusMinutes(2),
                                    id,
                                    exceptions.now(),
                                    exceptions.now());
                    return saved == 1 ? new Claim(row, token) : null;
                });
    }

    private boolean live(Claim claim) {
        return Boolean.TRUE.equals(
                transactions.execute(
                        tx -> {
                            var order = orders.lockById(claim.row().orderId());
                            var state = states.lock(claim.row().orderId());
                            var row = find(claim.row().id());
                            if (!current(row, claim.token())) return false;
                            if (!valid(row, order, state)) {
                                invalidate(row.id(), claim.token());
                                return false;
                            }
                            return true;
                        }));
    }

    boolean confirm(Long id, String token, LocalDateTime persisted) {
        var prior = find(id);
        if (prior == null) return false;
        return Boolean.TRUE.equals(
                transactions.execute(
                        tx -> {
                            var order = orders.lockById(prior.orderId());
                            var state = states.lock(prior.orderId());
                            var row = find(id);
                            if (!current(row, token)) return false;
                            boolean valid = valid(row, order, state);
                            int saved =
                                    jdbc.update(
                                            "UPDATE order_fulfillment_notice SET status=?,persisted_at_utc=COALESCE(persisted_at_utc,?),claim_token=NULL,claim_until_utc=NULL,last_error=NULL WHERE id=? AND claim_token=? AND claim_until_utc>?",
                                            valid ? "SUCCEEDED" : "INVALID",
                                            persisted,
                                            id,
                                            token,
                                            exceptions.now());
                            return saved == 1 && valid;
                        }));
    }

    private boolean current(NoticeRow row, String token) {
        return row != null
                && "PROCESSING".equals(row.status())
                && Objects.equals(row.claimToken(), token)
                && row.claimUntilUtc().isAfter(exceptions.now());
    }

    private void invalidate(Long id, String token) {
        if (token == null)
            jdbc.update(
                    "UPDATE order_fulfillment_notice SET status='INVALID',claim_token=NULL,claim_until_utc=NULL WHERE id=? AND status IN ('PENDING','PROCESSING')",
                    id);
        else
            jdbc.update(
                    "UPDATE order_fulfillment_notice SET status='INVALID',claim_token=NULL,claim_until_utc=NULL WHERE id=? AND status='PROCESSING' AND claim_token=? AND claim_until_utc>?",
                    id,
                    token,
                    exceptions.now());
    }

    private boolean valid(NoticeRow row, Order order, OrderFulfillment state) {
        if (order == null
                || state == null
                || !Objects.equals(order.getMerchantId(), row.merchantId())) return false;
        if ("USER".equals(row.receiverType())
                && !Objects.equals(order.getUserId(), row.receiverId())) return false;
        if ("ISSUE_RESOLVED".equals(row.phase()))
            return jdbc.queryForObject(
                            "SELECT COUNT(*) FROM order_fulfillment_issue WHERE id=? AND order_id=? AND status='RESOLVED'",
                            Integer.class,
                            row.targetId(),
                            order.getId())
                    == 1;
        boolean manualPickup =
                "PICKUP_CASE".equals(row.targetType()) && "PICKUP_MANUAL".equals(row.phase());
        // 退款到账后仍可能等待资源收尾；人工通知是否需要投递由原案件及认领状态决定。
        if (FulfillmentExceptionService.terminal(order.getStatus()) && !manualPickup) return false;
        if (Set.of("PICKUP_CASE", "PICKUP_PROPOSAL").contains(row.targetType()))
            return pickups != null
                    && pickups.ready()
                    && (manualPickup || !RefundStatus.isBlocking(order.getRefundStatus()))
                    && pickups.noticeValid(row);
        if ("PROMISE".equals(row.targetType()))
            return jdbc.queryForObject(
                            "SELECT COUNT(*) FROM order_fulfillment_promise WHERE order_id=?",
                            Integer.class,
                            order.getId())
                    == 1;
        if ("ESTIMATE".equals(row.targetType()))
            return jdbc.queryForObject(
                                    "SELECT COUNT(*) FROM order_fulfillment_estimate WHERE order_id=? AND estimate_version=?",
                                    Integer.class,
                                    order.getId(),
                                    row.targetId())
                            == 1
                    && ("DELIVERY".equals(order.getFulfillmentMode())
                            ? state.getDeliveredTime() == null
                            : !"READY".equals(state.getPreparationStatus()));
        if ("DELAY".equals(row.targetType())) {
            var delay = exceptions.delay(row.targetId());
            return delay != null
                    && Objects.equals(delay.orderId(), order.getId())
                    && "ACTIVE".equals(delay.trackingStatus())
                    && (!"DELAY_REMINDER".equals(row.phase())
                            || delay.escalatedAtUtc() == null
                                    && "MERCHANT".equals(delay.handlingStatus())
                                    && Objects.equals(row.sequenceNo(), delay.reminderSequence()))
                    && (!"DELAY_ESCALATED".equals(row.phase()) || delay.claimedBy() == null);
        }
        if ("ISSUE".equals(row.targetType())) {
            var handling = exceptions.issue(row.targetId());
            return handling != null
                    && handling.claimedBy() == null
                    && jdbc.queryForObject(
                                    "SELECT COUNT(*) FROM order_fulfillment_issue WHERE id=? AND order_id=? AND status='OPEN'",
                                    Integer.class,
                                    row.targetId(),
                                    order.getId())
                            == 1;
        }
        return false;
    }

    private NoticeRow find(Long id) {
        var rows =
                jdbc.query(
                        "SELECT * FROM order_fulfillment_notice WHERE id=?",
                        new DataClassRowMapper<>(NoticeRow.class),
                        id);
        return rows.isEmpty() ? null : rows.getFirst();
    }

    record Claim(NoticeRow row, String token) {}

    record NoticeRow(
            Long id,
            Long orderId,
            String targetType,
            Long targetId,
            String phase,
            Integer sequenceNo,
            String receiverType,
            Long receiverId,
            Long merchantId,
            String businessKey,
            String payloadJson,
            String status,
            String claimToken,
            LocalDateTime claimUntilUtc,
            Integer retryCount,
            LocalDateTime nextRetryAtUtc,
            LocalDateTime createdAtUtc,
            LocalDateTime persistedAtUtc,
            String lastError) {}
}
