package com.foodorder.aichat.client.dto;

public record AssistantOrderPreviewCommand(
        Long addressId,
        Long couponId,
        String remark,
        String fulfillmentMode
) {
    public AssistantOrderPreviewCommand(Long addressId, Long couponId, String remark) {
        this(addressId, couponId, remark, null);
    }
}
