package com.foodorder.review.vo;

import java.time.LocalDateTime;

public record MerchantReviewSummaryVO(
        Long reviewId,
        Long merchantId,
        Integer rating,
        String content,
        String followUpContent,
        String replyStatus,
        LocalDateTime createTime
) {
}
