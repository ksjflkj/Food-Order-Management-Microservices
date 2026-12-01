package com.foodorder.order.vo;

import java.time.Instant;

public record AssistantRefundSubmittedVO(
        Long orderId,
        String orderNo,
        String refundStatus,
        String refundMode,
        String message,
        String orderPath,
        Instant submittedAt
) {
}
