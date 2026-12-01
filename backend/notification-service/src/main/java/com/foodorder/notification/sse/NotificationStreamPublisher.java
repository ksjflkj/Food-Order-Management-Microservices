package com.foodorder.notification.sse;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.foodorder.notification.config.NotificationSseProperties;
import com.foodorder.notification.metrics.NotificationSseMetrics;
import com.foodorder.notification.vo.NotificationVO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/**
 * 通知写入成功后，把整条 NotificationVO 广播到 Redis，让持有该接收人连接的实例推送给前端。
 * best-effort：广播失败不影响写库（通知已落库，前端下次轮询/重连仍能看到），仅记日志。
 */
@Component
@Slf4j
public class NotificationStreamPublisher {

    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;
    private final NotificationSseMetrics metrics;
    private final int minSubscribers;

    /** Kept for focused tests and compatibility callers that do not provide metrics. */
    public NotificationStreamPublisher(StringRedisTemplate redisTemplate, ObjectMapper objectMapper) {
        this(redisTemplate, objectMapper, NotificationSseMetrics.noop(), 1);
    }

    public NotificationStreamPublisher(
            StringRedisTemplate redisTemplate,
            ObjectMapper objectMapper,
            NotificationSseMetrics metrics
    ) {
        this(redisTemplate, objectMapper, metrics, 1);
    }

    @Autowired
    public NotificationStreamPublisher(
            StringRedisTemplate redisTemplate,
            ObjectMapper objectMapper,
            NotificationSseMetrics metrics,
            NotificationSseProperties properties
    ) {
        this(redisTemplate, objectMapper, metrics, properties.getBroadcastMinSubscribers());
    }

    NotificationStreamPublisher(
            StringRedisTemplate redisTemplate,
            ObjectMapper objectMapper,
            NotificationSseMetrics metrics,
            int minSubscribers
    ) {
        this.redisTemplate = redisTemplate;
        this.objectMapper = objectMapper;
        this.metrics = metrics;
        this.minSubscribers = minSubscribers;
    }

    public void publish(NotificationVO notification) {
        String payload;
        try {
            payload = NotificationStreamPayload.serialize(objectMapper, notification);
        } catch (JsonProcessingException | RuntimeException ex) {
            metrics.recordPublishFailure(NotificationSseMetrics.PublishFailureReason.SERIALIZATION);
            metrics.recordBroadcastPublishOutcome(
                    NotificationSseMetrics.BroadcastPublishOutcome.SERIALIZATION_FAILED);
            log.warn("Failed to publish notification to SSE stream, notificationId={}, reason={}",
                    notification == null ? null : notification.getId(), ex.getMessage());
            return;
        }
        try {
            Long subscriberCount = redisTemplate.convertAndSend(SseChannels.NOTIFICATION_STREAM, payload);
            if (subscriberCount == null) {
                metrics.recordPublishFailure(NotificationSseMetrics.PublishFailureReason.REDIS_PUBLISH);
                metrics.recordBroadcastPublishOutcome(
                        NotificationSseMetrics.BroadcastPublishOutcome.REDIS_FAILED);
                log.warn("Failed to publish notification to SSE stream, notificationId={}, reason=null subscriber count",
                        notification == null ? null : notification.getId());
                return;
            }
            NotificationSseMetrics.BroadcastPublishOutcome outcome = publishOutcome(subscriberCount);
            metrics.recordBroadcastPublishOutcome(outcome);
            if (outcome == NotificationSseMetrics.BroadcastPublishOutcome.DELIVERED) {
                log.info("[sse-publisher] published notificationId={}, target={}:{}, subscribers={}",
                        notification == null ? null : notification.getId(),
                        notification == null ? null : notification.getReceiverType(),
                        notification == null ? null : notification.getReceiverId(),
                        subscriberCount);
            } else {
                log.warn("[sse-publisher] incomplete broadcast notificationId={}, target={}:{}, subscribers={}, required={}",
                        notification == null ? null : notification.getId(),
                        notification == null ? null : notification.getReceiverType(),
                        notification == null ? null : notification.getReceiverId(),
                        subscriberCount,
                        minSubscribers);
            }
        } catch (RuntimeException ex) {
            metrics.recordPublishFailure(NotificationSseMetrics.PublishFailureReason.REDIS_PUBLISH);
            metrics.recordBroadcastPublishOutcome(NotificationSseMetrics.BroadcastPublishOutcome.REDIS_FAILED);
            log.warn("Failed to publish notification to SSE stream, notificationId={}, reason={}",
                    notification == null ? null : notification.getId(), ex.getMessage());
        }
    }

    private NotificationSseMetrics.BroadcastPublishOutcome publishOutcome(long subscriberCount) {
        if (subscriberCount <= 0) {
            return NotificationSseMetrics.BroadcastPublishOutcome.NO_SUBSCRIBER;
        }
        if (subscriberCount < minSubscribers) {
            return NotificationSseMetrics.BroadcastPublishOutcome.UNDER_REPLICATED;
        }
        return NotificationSseMetrics.BroadcastPublishOutcome.DELIVERED;
    }
}
