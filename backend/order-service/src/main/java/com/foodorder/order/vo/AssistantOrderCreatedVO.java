package com.foodorder.order.vo;

import java.math.BigDecimal;

public record AssistantOrderCreatedVO(
        Long orderId,
        String orderNo,
        BigDecimal totalAmount,
        String status
) {
    public static AssistantOrderCreatedVO from(OrderCreateVO order) {
        return new AssistantOrderCreatedVO(
                order.getOrderId(), order.getOrderNo(), order.getTotalAmount(), "PENDING_PAYMENT"
        );
    }
}
