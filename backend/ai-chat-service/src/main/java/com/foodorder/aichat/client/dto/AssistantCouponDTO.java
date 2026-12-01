package com.foodorder.aichat.client.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record AssistantCouponDTO(
        Long id,
        Long merchantId,
        String merchantName,
        String name,
        String type,
        BigDecimal value,
        BigDecimal minAmount,
        LocalDateTime endTime,
        String status,
        String runtimeStatus,
        Long ownedCount
) {
}
