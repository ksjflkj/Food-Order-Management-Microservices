package com.foodorder.aichat.client.dto;

import java.time.LocalDateTime;

public record AssistantActivityDTO(
        Long id,
        String name,
        String description,
        String rules,
        LocalDateTime startTime,
        LocalDateTime endTime,
        Long merchantId,
        String merchantName
) {
}
