package com.foodorder.aichat.client.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public record MerchantOrderWorkbenchDTO(
        long todayOrderCount,
        long pendingAcceptanceCount,
        long preparingCount,
        long readyCount,
        long refundReviewCount,
        Long oldestPendingMinutes,
        List<Item> items,
        LocalDateTime queriedAt
) {
    public record Item(
            Long id,
            String orderNo,
            Long merchantId,
            String merchantName,
            BigDecimal totalAmount,
            String status,
            String refundStatus,
            String attentionType,
            LocalDateTime createdAt,
            Long waitingMinutes
    ) {
    }
}
