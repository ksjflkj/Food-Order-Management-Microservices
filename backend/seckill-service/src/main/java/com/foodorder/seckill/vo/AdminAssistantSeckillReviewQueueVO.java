package com.foodorder.seckill.vo;

import java.time.LocalDateTime;
import java.util.List;

/** Assistant-only, bounded and read-only summary of seckill review/operations. */
public record AdminAssistantSeckillReviewQueueVO(
        long pendingReviewCount,
        long operationalAlertCount,
        LocalDateTime queriedAt,
        List<Item> items
) {
    public AdminAssistantSeckillReviewQueueVO {
        items = items == null ? List.of() : List.copyOf(items);
    }

    public record Item(
            Long activityId,
            Long merchantId,
            String title,
            String status,
            LocalDateTime startTime,
            String attentionType,
            String attentionSummary
    ) {
    }
}
