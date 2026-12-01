package com.foodorder.aichat.client.dto;

import java.time.LocalDateTime;
import java.util.List;

public record AdminAssistantReviewModerationQueueDTO(
        long lowRatingCount,
        long pendingReplyCount,
        LocalDateTime periodStart,
        LocalDateTime periodEnd,
        LocalDateTime queriedAt,
        List<Item> items
) {
    public AdminAssistantReviewModerationQueueDTO {
        items = items == null ? List.of() : List.copyOf(items);
    }

    public record Item(Long reviewId, Long merchantId, Integer rating, String content,
                       String replyStatus, LocalDateTime createTime, String attentionType) {}
}
