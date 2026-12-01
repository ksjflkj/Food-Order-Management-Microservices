package com.foodorder.notification.sse;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.foodorder.notification.metrics.NotificationSseMetrics;
import com.foodorder.notification.vo.NotificationVO;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.connection.Message;
import org.springframework.data.redis.connection.MessageListener;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;

/**
 * 订阅 Redis 通知频道，把广播来的通知投递给本实例上匹配接收人的 SSE 连接。
 * 每个实例都会收到全部广播，但只有持有该接收人连接的实例真正推送（registry 查不到就静默丢弃）。
 */
@Component
@Slf4j
public class NotificationStreamSubscriber implements MessageListener {

    private final SseConnectionRegistry registry;
    private final ObjectMapper objectMapper;
    private final NotificationSseMetrics metrics;

    public NotificationStreamSubscriber(SseConnectionRegistry registry, ObjectMapper objectMapper) {
        this(registry, objectMapper, NotificationSseMetrics.noop());
    }

    @Autowired
    public NotificationStreamSubscriber(
            SseConnectionRegistry registry,
            ObjectMapper objectMapper,
            NotificationSseMetrics metrics
    ) {
        this.registry = registry;
        this.objectMapper = objectMapper;
        this.metrics = metrics;
    }

    @Override
    public void onMessage(Message message, byte[] pattern) {
        Map<String, String> previousMdc = MDC.getCopyOfContextMap();
        try {
            // Redis listener threads are reused. Start each message with no inherited
            // trace value so malformed/legacy messages cannot borrow a prior request id.
            MDC.remove(NotificationStreamPayload.TRACE_ID_FIELD);
            NotificationVO notification;
            try {
                String body = new String(message.getBody(), StandardCharsets.UTF_8);
                JsonNode root = objectMapper.readTree(body);
                String traceId = NotificationStreamPayload.extractTraceId(root);
                // A legacy message has no trace id; the value stays absent for this callback.
                if (traceId == null) {
                    MDC.remove(NotificationStreamPayload.TRACE_ID_FIELD);
                } else {
                    MDC.put(NotificationStreamPayload.TRACE_ID_FIELD, traceId);
                }
                Long publishedAt = NotificationStreamPayload.extractPublishedAtEpochMillis(root);
                if (publishedAt != null) {
                    long delayMillis = Math.max(0L, System.currentTimeMillis() - publishedAt);
                    metrics.recordBroadcastReceiveDelay(Duration.ofMillis(delayMillis));
                }
                notification = NotificationStreamPayload.toNotification(objectMapper, root);
            } catch (Exception ex) {
                metrics.recordBroadcastConsumeOutcome(
                        NotificationSseMetrics.BroadcastConsumeOutcome.INVALID_PAYLOAD);
                log.warn("Failed to parse notification stream message, reason={}", ex.getMessage());
                return;
            }

            if (notification.getReceiverType() == null) {
                metrics.recordBroadcastConsumeOutcome(
                        NotificationSseMetrics.BroadcastConsumeOutcome.MISSING_RECEIVER);
                return;
            }
            SseEmitter.SseEventBuilder event = SseEmitter.event()
                    .name(SseEventType.NOTIFICATION)
                    .data(notification);
            int delivered;
            try {
                delivered = registry.dispatch(notification.getReceiverType(), notification.getReceiverId(), event);
            } catch (RuntimeException exception) {
                metrics.recordBroadcastConsumeOutcome(
                        NotificationSseMetrics.BroadcastConsumeOutcome.DISPATCH_FAILED);
                throw exception;
            }
            metrics.recordBroadcastConsumeOutcome(
                    NotificationSseMetrics.BroadcastConsumeOutcome.PROCESSED);
            log.info("[sse-subscriber] received notificationId={}, target={}:{}, deliveredToConnections={}",
                    notification.getId(), notification.getReceiverType(), notification.getReceiverId(), delivered);
        } finally {
            restoreMdc(previousMdc);
        }
    }

    private static void restoreMdc(Map<String, String> context) {
        if (context == null || context.isEmpty()) {
            MDC.clear();
        } else {
            MDC.setContextMap(context);
        }
    }
}
