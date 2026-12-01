package com.foodorder.aichat.client.dto;

import java.math.BigDecimal;

public record AssistantOrderCreatedDTO(
        Long orderId,
        String orderNo,
        BigDecimal totalAmount,
        String status
) {
}
