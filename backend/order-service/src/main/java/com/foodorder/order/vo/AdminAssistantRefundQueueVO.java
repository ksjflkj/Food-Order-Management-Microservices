package com.foodorder.order.vo;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public record AdminAssistantRefundQueueVO(
        long total,
        long pendingCount,
        long rejectedCount,
        long arbitratingCount,
        long processingCount,
        long refundedCount,
        BigDecimal pendingAmount,
        Long oldestPendingMinutes,
        LocalDateTime queriedAt,
        List<Item> items
) {
    public AdminAssistantRefundQueueVO {
        pendingAmount = pendingAmount == null ? BigDecimal.ZERO : pendingAmount;
        items = items == null ? List.of() : List.copyOf(items);
    }

    public record Item(
            Long orderId,
            String orderNo,
            Long merchantId,
            String merchantName,
            BigDecimal orderAmount,
            String refundStatus,
            LocalDateTime createTime,
            LocalDateTime updatedAt,
            String attentionType
    ) {
    }
}
