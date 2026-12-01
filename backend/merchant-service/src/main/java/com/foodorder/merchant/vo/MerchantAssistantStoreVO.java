package com.foodorder.merchant.vo;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record MerchantAssistantStoreVO(
        Long merchantId,
        String shopName,
        String approvalStatus,
        boolean open,
        BigDecimal rating,
        LocalDateTime updatedAt
) {
}
