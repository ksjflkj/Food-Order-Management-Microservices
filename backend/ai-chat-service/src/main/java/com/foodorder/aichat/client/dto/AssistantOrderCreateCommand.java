package com.foodorder.aichat.client.dto;

import java.math.BigDecimal;

public record AssistantOrderCreateCommand(
        String actionId,
        String previewVersion,
        BigDecimal expectedPayableAmount,
        Long addressId,
        Long couponId,
        String remark,
        String fulfillmentMode,
        String quoteNo
) {
    public AssistantOrderCreateCommand(String actionId, String previewVersion, BigDecimal expectedPayableAmount,
                                       Long addressId, Long couponId, String remark) {
        this(actionId, previewVersion, expectedPayableAmount, addressId, couponId, remark, null, null);
    }
}
