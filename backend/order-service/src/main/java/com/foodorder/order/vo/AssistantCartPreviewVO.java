package com.foodorder.order.vo;

import com.foodorder.order.constant.AssistantCartOperation;

import java.math.BigDecimal;

public record AssistantCartPreviewVO(
        AssistantCartOperation operation,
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
