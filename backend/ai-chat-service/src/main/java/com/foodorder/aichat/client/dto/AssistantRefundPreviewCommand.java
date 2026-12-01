package com.foodorder.aichat.client.dto;

import com.foodorder.common.constant.RefundReasonCode;

public record AssistantRefundPreviewCommand(
        RefundReasonCode reasonCode,
        String details
) {
}
