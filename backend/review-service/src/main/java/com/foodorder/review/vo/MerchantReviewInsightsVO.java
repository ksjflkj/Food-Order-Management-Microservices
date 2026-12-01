package com.foodorder.review.vo;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

public record MerchantReviewInsightsVO(
        Integer days,
        LocalDateTime periodStart,
        LocalDateTime periodEnd,
        int reviewCount,
        BigDecimal averageRating,
        int lowRatingCount,
        int pendingReplyCount,
        Map<String, Integer> topicCounts,
        List<MerchantReviewSummaryVO> reviews
) {
}
