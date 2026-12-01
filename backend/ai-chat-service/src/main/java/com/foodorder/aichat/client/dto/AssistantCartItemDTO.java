package com.foodorder.aichat.client.dto;

import java.math.BigDecimal;

public record AssistantCartItemDTO(
        Long cartItemId,
        Long dishId,
        Long skuId,
        Long merchantId,
        String merchantName,
        String dishName,
        String dishImage,
        BigDecimal price,
        Integer quantity,
        Integer stock,
        String selectedSpecs
) {
}
