package com.foodorder.merchant.service.impl;

import com.foodorder.merchant.client.dto.NotificationCreateDTO;
import com.foodorder.merchant.entity.MerchantNotificationOutbox;
import com.foodorder.merchant.mapper.MerchantNotificationOutboxMapper;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.UUID;

@Service
public class MerchantNotificationPublisher {
    static final String STATUS_PENDING = "PENDING";
    static final String STATUS_PROCESSING = "PROCESSING";
    static final String STATUS_SUCCESS = "SUCCESS";
    static final String STATUS_FAILED = "FAILED";

    private final MerchantNotificationOutboxMapper outboxMapper;

    public MerchantNotificationPublisher(MerchantNotificationOutboxMapper outboxMapper) {
        this.outboxMapper = outboxMapper;
    }

    public void enqueue(NotificationCreateDTO notification) {
        LocalDateTime now = LocalDateTime.now();
        MerchantNotificationOutbox event = new MerchantNotificationOutbox();
        event.setRequestNo(notification.getRequestNo() == null ? "merchant-notification:" + UUID.randomUUID() : notification.getRequestNo());
        event.setReceiverType(notification.getReceiverType());
        event.setReceiverId(notification.getReceiverId());
        event.setCategory(notification.getCategory());
        event.setTitle(notification.getTitle());
        event.setContent(notification.getContent());
        event.setBizType(notification.getBizType());
        event.setBizId(notification.getBizId());
        event.setLevel(notification.getLevel());
        event.setStatus(STATUS_PENDING);
        event.setRetryCount(0);
        event.setNextRetryTime(now);
        event.setCreateTime(now);
        event.setUpdateTime(now);
        if (outboxMapper.insert(event)!=1) throw new com.foodorder.common.exception.BusinessException(409,"必要通知未持久化");
    }
}
