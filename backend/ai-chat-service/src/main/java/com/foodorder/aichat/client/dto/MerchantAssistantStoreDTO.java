package com.foodorder.aichat.client.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record MerchantAssistantStoreDTO(
        Long merchantId,
        String shopName,
        String approvalStatus,
        boolean open,
        BigDecimal rating,
        LocalDateTime updatedAt
) {
}
