package com.foodorder.aichat.client.dto;

import java.time.LocalDateTime;

public record AssistantReviewDTO(
        Long id,
        Long merchantId,
        String merchantName,
        Integer rating,
        String content,
        String merchantReply,
        String followUpContent,
        LocalDateTime createTime
) {
}
