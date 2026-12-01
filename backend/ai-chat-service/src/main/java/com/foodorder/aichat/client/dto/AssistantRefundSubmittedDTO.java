package com.foodorder.aichat.client.dto;

import java.time.Instant;

public record AssistantRefundSubmittedDTO(
        Long orderId,
        String orderNo,
        String refundStatus,
        String refundMode,
        String message,
        String orderPath,
        Instant submittedAt
) {
}
