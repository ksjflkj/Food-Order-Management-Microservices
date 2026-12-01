package com.foodorder.merchant.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public record SettlementBaselineDTO(
        @NotNull @Positive Long merchantId,
        @NotNull @Positive Long orderId,
        @NotBlank @Size(max = 100) String requestNo,
        @NotBlank @Size(max = 64) String ruleVersion,
        @NotNull @DecimalMin("0") BigDecimal userPaid,
        @NotNull @DecimalMin("0") BigDecimal platformSubsidy,
        BigDecimal goodsAmount,
        BigDecimal merchantDiscount,
        BigDecimal packagingFee,
        BigDecimal deliveryFee,
        String completedAt) {
    public SettlementBaselineDTO(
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

    public SettlementBaselineDTO(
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
