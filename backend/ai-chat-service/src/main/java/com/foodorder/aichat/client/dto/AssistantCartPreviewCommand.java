package com.foodorder.aichat.client.dto;

public record AssistantCartPreviewCommand(
        String operation,
        Long cartItemId,
        Long dishId,
        Long skuId,
        Integer quantity,
        String selectedSpecs
) {
}
