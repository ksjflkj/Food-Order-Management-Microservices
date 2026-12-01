package com.foodorder.order.client.dto;

import java.math.BigDecimal;

public record PointOrderRewardV2DTO(
        Long userId, Long orderId, String requestNo, BigDecimal goodsPaid) {}
