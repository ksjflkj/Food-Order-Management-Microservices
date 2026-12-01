package com.foodorder.order.vo;

import java.time.OffsetDateTime;

public record FulfillmentEstimateChangeVO(Long id, String requestNo, Long estimateVersion, String actorType,
        Long actorId, String reason, OffsetDateTime previousReadyAt, OffsetDateTime previousDeliveryAt,
        OffsetDateTime readyAt, OffsetDateTime deliveryAt, OffsetDateTime createdAt) { }
