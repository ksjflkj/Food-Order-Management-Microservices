package com.foodorder.order.client.dto;

import java.math.BigDecimal;

public record MerchantSettlementBaselineDTO(
        Long merchantId,
        Long orderId,
        String requestNo,
        String ruleVersion,
        BigDecimal userPaid,
        BigDecimal platformSubsidy,
        BigDecimal goodsAmount,
        BigDecimal merchantDiscount,
        BigDecimal packagingFee,
        BigDecimal deliveryFee,
        String completedAt) {
    public MerchantSettlementBaselineDTO(
            Long merchantId,
            Long orderId,
            String requestNo,
            String ruleVersion,
            BigDecimal userPaid,
            BigDecimal platformSubsidy) {
        this(
                merchantId,
                orderId,
                requestNo,
                ruleVersion,
                userPaid,
                platformSubsidy,
                null,
                null,
                null,
                null,
                (String) null);
    }

    public MerchantSettlementBaselineDTO(
            Long merchantId,
            Long orderId,
            String requestNo,
            String ruleVersion,
            BigDecimal userPaid,
            BigDecimal platformSubsidy,
            BigDecimal goodsAmount,
            BigDecimal merchantDiscount,
            BigDecimal packagingFee,
            BigDecimal deliveryFee,
            java.time.LocalDateTime completedAt) {
        this(
                merchantId,
                orderId,
                requestNo,
                ruleVersion,
                userPaid,
                platformSubsidy,
                goodsAmount,
                merchantDiscount,
                packagingFee,
                deliveryFee,
                completedAt == null
                        ? null
                        : completedAt.toInstant(java.time.ZoneOffset.UTC).toString());
    }
}
