package com.foodorder.aichat.client.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

public record MerchantReviewInsightsDTO(
        Integer days,
        LocalDateTime periodStart,
        LocalDateTime periodEnd,
        int reviewCount,
        BigDecimal averageRating,
        int lowRatingCount,
        int pendingReplyCount,
        Map<String, Integer> topicCounts,
        List<Review> reviews
) {
    public record Review(
            Long reviewId,
            Long merchantId,
            Integer rating,
            String content,
            String followUpContent,
            String replyStatus,
            LocalDateTime createTime
    ) {
    }
}
