package com.foodorder.marketing.vo;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record AssistantCouponVO(
        Long id,
        Long merchantId,
        String merchantName,
        String name,
        String type,
        BigDecimal value,
        BigDecimal minAmount,
        LocalDateTime endTime,
        String status,
        String runtimeStatus,
        Long ownedCount
) {
    public static AssistantCouponVO from(CouponVO coupon) {
        return new AssistantCouponVO(
                coupon.getId(),
                coupon.getMerchantId(),
                coupon.getMerchantName(),
                coupon.getName(),
                coupon.getType(),
                coupon.getValue(),
                coupon.getMinAmount(),
                coupon.getEndTime(),
                coupon.getStatus(),
                coupon.getRuntimeStatus(),
                coupon.getOwnedCount()
        );
    }
}
