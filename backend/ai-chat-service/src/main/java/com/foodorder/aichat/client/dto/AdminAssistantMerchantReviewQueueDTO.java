package com.foodorder.aichat.client.dto;

import java.time.LocalDateTime;
import java.util.List;

public record AdminAssistantMerchantReviewQueueDTO(
        long total,
        LocalDateTime oldestApplicationTime,
        LocalDateTime queriedAt,
        List<Item> items
) {
    public AdminAssistantMerchantReviewQueueDTO {
        items = items == null ? List.of() : List.copyOf(items);
    }

    public record Item(Long merchantId, String shopName, String approvalStatus, LocalDateTime createdAt) {}
}
