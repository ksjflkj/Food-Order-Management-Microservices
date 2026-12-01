package com.foodorder.merchant.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.foodorder.common.exception.BusinessException;
import com.foodorder.common.result.Result;
import com.foodorder.merchant.client.NotificationInternalClient;
import com.foodorder.merchant.client.dto.NotificationCreateDTO;
import com.foodorder.merchant.config.MerchantNotificationDispatchProperties;
import com.foodorder.merchant.entity.MerchantNotificationOutbox;
import com.foodorder.merchant.mapper.MerchantNotificationOutboxMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;
import java.util.function.LongSupplier;

@Service
@Slf4j
public class MerchantNotificationDispatcher {
    private static final int MAX_ERROR_LENGTH = 500;
    static final long STALE_PROCESSING_MINUTES = 5L;

    private final MerchantNotificationOutboxMapper outboxMapper;
    private final NotificationInternalClient notificationClient;
    private final long batchDeadlineNanos;
    private final LongSupplier nanoTime;
    private ObjectProvider<MerchantChatService> chats;

    private static final MerchantNotificationDispatchProperties DEFAULT_PROPERTIES =
            new MerchantNotificationDispatchProperties(Duration.ofSeconds(60));

    public MerchantNotificationDispatcher(
            MerchantNotificationOutboxMapper outboxMapper,
            NotificationInternalClient notificationClient) {
        this(outboxMapper, notificationClient, DEFAULT_PROPERTIES.batchDeadline(), System::nanoTime);
    }

    @Autowired
    public MerchantNotificationDispatcher(
            MerchantNotificationOutboxMapper outboxMapper,
            NotificationInternalClient notificationClient,
            MerchantNotificationDispatchProperties dispatchProperties,
            ObjectProvider<MerchantChatService> chats) {
        this(outboxMapper, notificationClient, dispatchProperties.batchDeadline(), System::nanoTime);
        this.chats = chats;
    }

    public MerchantNotificationDispatcher(MerchantNotificationOutboxMapper outboxMapper,
            NotificationInternalClient notificationClient, MerchantNotificationDispatchProperties dispatchProperties) {
        this(outboxMapper, notificationClient, dispatchProperties.batchDeadline(), System::nanoTime);
    }

    MerchantNotificationDispatcher(
            MerchantNotificationOutboxMapper outboxMapper,
            NotificationInternalClient notificationClient,
            Duration batchDeadline,
            LongSupplier nanoTime) {
        this.outboxMapper = outboxMapper;
        this.notificationClient = notificationClient;
        Duration effectiveDeadline = Objects.requireNonNull(batchDeadline, "batchDeadline");
        if (effectiveDeadline.isZero() || effectiveDeadline.isNegative()
                || effectiveDeadline.compareTo(Duration.ofMinutes(STALE_PROCESSING_MINUTES)) >= 0) {
            throw new IllegalArgumentException("batchDeadline must be positive and less than 5 minutes");
        }
        this.batchDeadlineNanos = effectiveDeadline.toNanos();
        this.nanoTime = Objects.requireNonNull(nanoTime, "nanoTime");
    }

    public int dispatchDueNotifications(LocalDateTime now, int batchSize) {
        long deadlineNanos = nanoTime.getAsLong() + batchDeadlineNanos;
        if (nanoTime.getAsLong() >= deadlineNanos) {
            log.info("Merchant notification dispatch batch deadline reached before scan");
            return 0;
        }
        // merchant_db 的 update_time 是 DATETIME（秒精度）；统一截断后再作为租约令牌，
        // 避免写入时被数据库截断、收尾 CAS 却仍带纳秒而永远匹配不到。
        LocalDateTime claimTime = now.withNano(0);
        LocalDateTime staleBefore = claimTime.minusMinutes(STALE_PROCESSING_MINUTES);
        List<MerchantNotificationOutbox> events = outboxMapper.selectDueForDispatch(
                claimTime, staleBefore, Math.max(1, batchSize));
        int successCount = 0;
        for (int index = 0; index < events.size(); index++) {
            if (nanoTime.getAsLong() >= deadlineNanos) {
                log.info("Merchant notification dispatch batch deadline reached, remainingEvents={}",
                        events.size() - index);
                break;
            }
            MerchantNotificationOutbox event = events.get(index);
            if (!claim(event, claimTime)) {
                continue;
            }
            try {
                if ("MERCHANT_CHAT".equals(event.getCategory()) && (chats == null || !chats.getObject().mayDeliver(
                        event.getBizType(), event.getBizId(), event.getReceiverId()))) {
                    outboxMapper.update(null, new com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper<MerchantNotificationOutbox>()
                            .eq("id", event.getId()).eq("status", "PROCESSING").eq("update_time", event.getUpdateTime())
                            .set("status", "SUPPRESSED").set("last_error", "CHAT_ACCESS_CHANGED").set("processed_time", claimTime));
                    continue;
                }
                send(event);
                markSuccess(event, claimTime);
                successCount++;
            } catch (Exception ex) {
                markFailed(event, claimTime, ex);
                log.warn("Merchant notification delivery failed, outboxId={}, retryCount={}, reason={}",
                        event.getId(), nextRetryCount(event), ex.getMessage());
            }
        }
        return successCount;
    }

    private boolean claim(MerchantNotificationOutbox event, LocalDateTime now) {
        MerchantNotificationOutbox update = new MerchantNotificationOutbox();
        update.setId(event.getId());
        update.setStatus(MerchantNotificationPublisher.STATUS_PROCESSING);
        update.setUpdateTime(now);
        LambdaQueryWrapper<MerchantNotificationOutbox> condition =
                new LambdaQueryWrapper<MerchantNotificationOutbox>()
                        .eq(MerchantNotificationOutbox::getId, event.getId())
                        .eq(MerchantNotificationOutbox::getStatus, event.getStatus());
        if (MerchantNotificationPublisher.STATUS_PROCESSING.equals(event.getStatus())) {
            condition.eq(MerchantNotificationOutbox::getUpdateTime, event.getUpdateTime());
        }
        boolean claimed = outboxMapper.update(update, condition) > 0;
        if (claimed) {
            // 后续 success/failed 必须携带本次租约令牌。若事件已因超时被新 worker 回收，
            // 旧 worker 的令牌不再匹配，不能覆盖新 owner 的处理结果。
            event.setUpdateTime(now);
        }
        return claimed;
    }

    private void send(MerchantNotificationOutbox event) {
        NotificationCreateDTO notification = new NotificationCreateDTO();
        notification.setReceiverType(event.getReceiverType());
        notification.setReceiverId(event.getReceiverId());
        notification.setCategory(event.getCategory());
        notification.setTitle(event.getTitle());
        notification.setContent(event.getContent());
        notification.setBizType(event.getBizType());
        notification.setBizId(event.getBizId());
        notification.setRequestNo(event.getRequestNo());
        notification.setLevel(event.getLevel());
        Result<?> result = notificationClient.create(notification);
        if (result == null || result.getCode() != 200) {
            throw new BusinessException(result == null ? "通知服务无响应" : result.getMessage());
        }
    }

    private void markSuccess(MerchantNotificationOutbox event, LocalDateTime now) {
        MerchantNotificationOutbox update = new MerchantNotificationOutbox();
        update.setId(event.getId());
        update.setStatus(MerchantNotificationPublisher.STATUS_SUCCESS);
        update.setLastError(null);
        update.setProcessedTime(now);
        update.setUpdateTime(now);
        outboxMapper.update(update, new LambdaQueryWrapper<MerchantNotificationOutbox>()
                .eq(MerchantNotificationOutbox::getId, event.getId())
                .eq(MerchantNotificationOutbox::getStatus,
                        MerchantNotificationPublisher.STATUS_PROCESSING)
                .eq(MerchantNotificationOutbox::getUpdateTime, event.getUpdateTime()));
    }

    private void markFailed(MerchantNotificationOutbox event, LocalDateTime now, Exception ex) {
        int retryCount = nextRetryCount(event);
        MerchantNotificationOutbox update = new MerchantNotificationOutbox();
        update.setId(event.getId());
        update.setStatus(MerchantNotificationPublisher.STATUS_FAILED);
        update.setRetryCount(retryCount);
        update.setNextRetryTime(now.plusMinutes(Math.min(30, retryCount * 2L)));
        update.setLastError(truncate(ex.getMessage()));
        update.setUpdateTime(now);
        outboxMapper.update(update, new LambdaQueryWrapper<MerchantNotificationOutbox>()
                .eq(MerchantNotificationOutbox::getId, event.getId())
                .eq(MerchantNotificationOutbox::getStatus,
                        MerchantNotificationPublisher.STATUS_PROCESSING)
                .eq(MerchantNotificationOutbox::getUpdateTime, event.getUpdateTime()));
    }

    private int nextRetryCount(MerchantNotificationOutbox event) {
        return event.getRetryCount() == null ? 1 : event.getRetryCount() + 1;
    }

    private String truncate(String message) {
        if (message == null || message.length() <= MAX_ERROR_LENGTH) {
            return message;
        }
        return message.substring(0, MAX_ERROR_LENGTH);
    }
}
