package com.foodorder.order.client.dto;

import java.math.BigDecimal;

public record PointRefundV2DTO(
        Long userId,
        Long orderId,
        String afterSaleNo,
        String requestNo,
        BigDecimal goodsPaid,
        BigDecimal goodsRefund) {}
