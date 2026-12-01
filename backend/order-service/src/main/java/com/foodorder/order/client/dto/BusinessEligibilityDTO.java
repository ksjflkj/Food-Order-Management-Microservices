package com.foodorder.order.client.dto;

import java.math.BigDecimal;

public record BusinessEligibilityDTO(
        Long merchantId,
        String merchantName,
        Long ruleVersion,
        boolean allowed,
        String reason,
        BigDecimal deliveryFee,
        BigDecimal minimumAmount,
        String timezone,
        String settlementRuleVersion) {
    public BusinessEligibilityDTO withSettlementRule(String rule) {
        return new BusinessEligibilityDTO(
                merchantId,
                merchantName,
                ruleVersion,
                allowed,
                reason,
                deliveryFee,
                minimumAmount,
                timezone,
                rule);
    }

    public BusinessEligibilityDTO(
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
