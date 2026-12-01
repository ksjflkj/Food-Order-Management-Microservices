package com.foodorder.order.vo;

import com.foodorder.order.constant.AssistantCartOperation;

public record AssistantCartMutationVO(
        String actionId,
        AssistantCartOperation operation,
        Long cartItemId,
        Integer quantity,
        String status
) {
}
