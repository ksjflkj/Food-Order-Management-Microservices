package com.foodorder.aichat.client.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record AssistantOrderSummaryDTO(
        Long id,
        String orderNo,
        Long merchantId,
        String merchantName,
        BigDecimal totalAmount,
        String status,
        String refundStatus,
        String refundMode,
        LocalDateTime expireTime,
        LocalDateTime afterSalesDeadline,
        boolean canCancel,
        boolean canApplyRefund,
        boolean canConfirmReceived,
        boolean canEscalate,
        boolean canReview,
        LocalDateTime createTime
) {
}
