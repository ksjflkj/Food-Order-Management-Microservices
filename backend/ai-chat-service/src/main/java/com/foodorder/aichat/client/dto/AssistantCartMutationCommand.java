package com.foodorder.aichat.client.dto;

public record AssistantCartMutationCommand(
        String actionId,
        String operation,
        Long cartItemId,
        Long dishId,
        Long skuId,
        String selectedSpecs,
        Integer expectedQuantity,
        Integer targetQuantity
) {
}
