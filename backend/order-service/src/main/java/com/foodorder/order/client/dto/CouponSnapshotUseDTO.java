package com.foodorder.order.client.dto;

import java.math.BigDecimal;

public record CouponSnapshotUseDTO(Long userId, Long couponId, Long orderId, Long merchantId,
                                   BigDecimal orderAmount, BigDecimal discountBudget, String expectedRuleDigest) { }
