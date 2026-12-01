package com.foodorder.aichat.client.dto;

import java.time.LocalDateTime;

public record MerchantReviewReplyDraftContextDTO(
        Long reviewId,
        Long merchantId,
        Integer rating,
        String content,
        String followUpContent,
        String replyStatus,
        LocalDateTime createTime
) {
}
