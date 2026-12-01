package com.foodorder.merchant.vo;

import java.time.LocalDateTime;
import java.util.List;

public record AdminAssistantMerchantReviewQueueVO(
        long total,
        LocalDateTime oldestApplicationTime,
        LocalDateTime queriedAt,
        List<Item> items
) {
    public AdminAssistantMerchantReviewQueueVO {
        items = items == null ? List.of() : List.copyOf(items);
    }

    public record Item(
            Long merchantId,
            String shopName,
            String approvalStatus,
            LocalDateTime createdAt
    ) {
    }
}
