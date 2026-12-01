package com.foodorder.aichat.client.dto;

import java.time.LocalDateTime;
import java.util.List;

public record AdminAssistantSeckillReviewQueueDTO(
        long pendingReviewCount,
        long operationalAlertCount,
        LocalDateTime queriedAt,
        List<Item> items
) {
    public AdminAssistantSeckillReviewQueueDTO {
        items = items == null ? List.of() : List.copyOf(items);
    }

    public record Item(Long activityId, Long merchantId, String title, String status,
                       LocalDateTime startTime, String attentionType, String attentionSummary) {}
}
