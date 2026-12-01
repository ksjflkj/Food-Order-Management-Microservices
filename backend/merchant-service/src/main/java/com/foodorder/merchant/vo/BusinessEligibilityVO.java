package com.foodorder.merchant.vo;

import java.math.BigDecimal;

public record BusinessEligibilityVO(
        Long merchantId,
        String merchantName,
        Long ruleVersion,
        boolean allowed,
        String reason,
        BigDecimal deliveryFee,
        BigDecimal minimumAmount,
        String timezone,
        String settlementRuleVersion) {
    public BusinessEligibilityVO(
            Long merchantId,
            String merchantName,
            Long ruleVersion,
            boolean allowed,
            String reason,
            BigDecimal deliveryFee,
            BigDecimal minimumAmount,
            String timezone) {
        this(
                merchantId,
                merchantName,
                ruleVersion,
                allowed,
                reason,
                deliveryFee,
                minimumAmount,
                timezone,
                null);
    }
}
