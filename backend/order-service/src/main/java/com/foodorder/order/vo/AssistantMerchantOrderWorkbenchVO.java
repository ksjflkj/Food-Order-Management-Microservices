package com.foodorder.order.vo;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public record AssistantMerchantOrderWorkbenchVO(
        long todayOrderCount,
        long pendingAcceptanceCount,
        long preparingCount,
        long readyCount,
        long refundReviewCount,
        Long oldestPendingMinutes,
        List<Item> items,
        LocalDateTime queriedAt
) {
    public AssistantMerchantOrderWorkbenchVO {
        items = items == null ? List.of() : List.copyOf(items);
    }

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
            long waitingMinutes
    ) {
    }
}
