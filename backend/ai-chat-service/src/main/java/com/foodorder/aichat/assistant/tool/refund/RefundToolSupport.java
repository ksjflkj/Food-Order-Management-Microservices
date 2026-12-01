package com.foodorder.aichat.assistant.tool.refund;

import com.foodorder.aichat.assistant.tool.AssistantReference;

final class RefundToolSupport {
    private RefundToolSupport() {
    }

    static AssistantReference orderReference(Long orderId, String orderNo, String orderPath) {
        return new AssistantReference(
                "ORDER",
                orderId.toString(),
                "订单 " + orderNo,
                orderPath
        );
    }
}
