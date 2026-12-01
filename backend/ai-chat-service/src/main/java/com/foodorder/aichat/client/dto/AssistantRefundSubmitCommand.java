package com.foodorder.aichat.client.dto;

import com.foodorder.common.constant.RefundReasonCode;

public record AssistantRefundSubmitCommand(
        String actionId,
        String previewVersion,
        RefundReasonCode reasonCode,
        String details
) {
}
