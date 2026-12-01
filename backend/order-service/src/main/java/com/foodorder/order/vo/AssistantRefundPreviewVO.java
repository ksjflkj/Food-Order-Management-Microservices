package com.foodorder.order.vo;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;

public record AssistantRefundPreviewVO(
        String previewVersion,
        Instant expiresAt,
        Long orderId,
        String orderNo,
        Long merchantId,
        String merchantName,
        BigDecimal orderAmount,
        String orderStatus,
        String refundStatus,
        String refundMode,
        String reasonCode,
        String reasonLabel,
        String details,
        String reason,
        LocalDateTime applicationDeadline,
        String processMessage,
        String orderPath
) {
}
