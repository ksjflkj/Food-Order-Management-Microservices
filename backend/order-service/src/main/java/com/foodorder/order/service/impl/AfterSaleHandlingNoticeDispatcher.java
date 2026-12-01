package com.foodorder.order.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.foodorder.common.result.OutcomeStatus;
import com.foodorder.order.client.MerchantInternalClient;
import com.foodorder.order.client.NotificationInternalClient;
import com.foodorder.order.client.dto.NotificationCreateDTO;
import com.foodorder.order.config.AfterSaleHandlingCapabilities;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

/** 通知由独立租约派发；确认只接受本次令牌，旧实例迟到不会重设仲裁期限。 */
@Service
public class AfterSaleHandlingNoticeDispatcher {
    private static final ObjectMapper JSON = new ObjectMapper();
    private final JdbcTemplate jdbc;
    private final NotificationInternalClient notifications;
    private final AfterSaleHandlingCoordinator handling;
    private final Clock clock;
    private final boolean ready;
    private final MerchantInternalClient merchants;

    public AfterSaleHandlingNoticeDispatcher(
            JdbcTemplate jdbc,
            NotificationInternalClient notifications,
            AfterSaleHandlingCoordinator handling,
            Clock clock,
            AfterSaleHandlingCapabilities capabilities,
            MerchantInternalClient merchants) {
        this.jdbc = jdbc;
        this.notifications = notifications;
        this.handling = handling;
        this.clock = clock;
        this.ready = capabilities.ready();
        this.merchants = merchants;
    }

    public int dispatch(int limit) {
        if (!ready) return 0;
        var due =
                jdbc.queryForList(
                        """
                (SELECT * FROM order_after_sale_handling_notice WHERE status='PENDING' AND (next_retry_time IS NULL OR next_retry_time<=?) ORDER BY id LIMIT ?)
                UNION ALL (SELECT * FROM order_after_sale_handling_notice WHERE status='PROCESSING' AND claim_until<=? ORDER BY id LIMIT ?)
                """,
                        handling.now(),
                        Math.max(1, Math.min(100, limit)),
                        handling.now(),
                        Math.max(1, Math.min(100, limit)));
        int succeeded = 0;
        for (var row : due) {
            Long id = ((Number) row.get("id")).longValue();
            String token = UUID.randomUUID().toString();
            try {
                if (jdbc.update(
                                """
                    UPDATE order_after_sale_handling_notice SET status='PROCESSING',claim_token=?,claim_until=?
                    WHERE id=? AND retry_count=? AND ((status='PENDING' AND (next_retry_time IS NULL OR next_retry_time<=?))
                        OR (status='PROCESSING' AND claim_until<=?))
                    """,
                                token,
                                handling.now().plusMinutes(2),
                                id,
                                row.get("retry_count"),
                                handling.now(),
                                handling.now())
                        != 1) continue;
                var payload =
                        JSON.readValue(
                                row.get("payload_json").toString(),
                                AfterSaleHandlingCoordinator.NoticePayload.class);
                var command = new NotificationCreateDTO();
                command.setReceiverType(row.get("receiver_type").toString());
                Long receiver = ((Number) row.get("receiver_id")).longValue();
                if ("MERCHANT".equals(command.getReceiverType()) && receiver == 0) {
                    var summary =
                            merchants.getMerchantSummary(
                                    ((Number) row.get("merchant_id")).longValue());
                    if (summary == null
                            || summary.getCode() != 200
                            || summary.getData() == null
                            || summary.getData().getUserId() == null
                            || summary.getOutcome() != null
                                    && summary.getOutcome() != OutcomeStatus.SUCCESS)
                        throw new IllegalStateException("Merchant recipient unavailable");
                    receiver = summary.getData().getUserId();
                    if (jdbc.update(
                                    "UPDATE order_after_sale_handling_notice SET receiver_id=? WHERE id=? AND status='PROCESSING' AND claim_token=? AND receiver_id=0",
                                    receiver,
                                    id,
                                    token)
                            != 1) continue;
                }
                // 处理表用 0 维持阶段唯一键；通知收件箱和 SSE 的平台广播契约使用 ADMIN/null。
                command.setReceiverId(
                        "ADMIN".equals(command.getReceiverType()) && receiver == 0
                                ? null
                                : receiver);
                command.setCategory("AFTER_SALE");
                command.setBizType("ORDER");
                command.setBizId(((Number) row.get("order_id")).longValue());
                command.setRequestNo(row.get("business_key").toString());
                command.setTitle(payload.title());
                command.setContent(payload.content());
                command.setLevel("INFO");
                var result = notifications.create(command);
                if (result == null
                        || result.getCode() != 200
                        || result.getOutcome() != null
                                && result.getOutcome() != OutcomeStatus.SUCCESS)
                    throw new IllegalStateException("Notification unconfirmed");
                LocalDateTime accepted = null;
                if ("REJECTED".equals(row.get("phase"))) {
                    // 站内通知返回首次落库时间；幂等重投仍使用原渠道时间，不能从重试时刻延长期限。
                    var fact = JSON.valueToTree(result.getData());
                    if (!fact.hasNonNull("createTime"))
                        throw new IllegalStateException("Notification timestamp missing");
                    accepted =
                            LocalDateTime.ofInstant(
                                    LocalDateTime.parse(fact.get("createTime").asText())
                                            .atZone(clock.getZone())
                                            .toInstant(),
                                    ZoneOffset.UTC);
                }
                handling.confirmNotice(id, token, accepted);
                succeeded++;
            } catch (Exception failure) {
                int retry = ((Number) row.get("retry_count")).intValue() + 1;
                try {
                    jdbc.update(
                            """
                        UPDATE order_after_sale_handling_notice SET status='PENDING',claim_token=NULL,claim_until=NULL,
                            retry_count=?,next_retry_time=?,last_error=? WHERE id=? AND status='PROCESSING' AND claim_token=?
                        """,
                            retry,
                            handling.now().plusSeconds(Math.min(300, 5L * Math.min(retry, 60))),
                            failure.getClass().getSimpleName(),
                            id,
                            token);
                } catch (RuntimeException persistenceFailure) {
                    org.slf4j.LoggerFactory.getLogger(getClass())
                            .warn("Handling notice retry persistence pending: noticeId={}", id);
                }
                org.slf4j.LoggerFactory.getLogger(getClass())
                        .warn(
                                "Handling notice pending: noticeId={}, error={}",
                                id,
                                failure.getClass().getSimpleName());
            }
        }
        return succeeded;
    }
}
