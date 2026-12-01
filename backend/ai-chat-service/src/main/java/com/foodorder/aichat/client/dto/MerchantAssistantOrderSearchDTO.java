package com.foodorder.aichat.client.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public record MerchantAssistantOrderSearchDTO(
        long total,
        List<Item> items
) {
    public record Item(
            Long id,
            String orderNo,
            Long merchantId,
            String merchantName,
            BigDecimal totalAmount,
            String status,
            String refundStatus,
            String sourceType,
            LocalDateTime createTime
    ) {
    }
}
