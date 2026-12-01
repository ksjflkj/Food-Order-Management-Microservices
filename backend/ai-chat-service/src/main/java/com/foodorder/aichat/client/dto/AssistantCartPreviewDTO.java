package com.foodorder.aichat.client.dto;

import java.math.BigDecimal;

public record AssistantCartPreviewDTO(
        String operation,
        Long cartItemId,
        Long dishId,
        Long skuId,
        Long merchantId,
        String merchantName,
        String dishName,
        String selectedSpecs,
        BigDecimal price,
        Integer stock,
        Integer expectedQuantity,
        Integer targetQuantity
) {
}
