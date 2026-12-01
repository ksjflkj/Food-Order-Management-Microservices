package com.foodorder.aichat.client.dto;

public record AssistantCartMutationDTO(
        String actionId,
        String operation,
        Long cartItemId,
        Integer quantity,
        String status
) {
}
