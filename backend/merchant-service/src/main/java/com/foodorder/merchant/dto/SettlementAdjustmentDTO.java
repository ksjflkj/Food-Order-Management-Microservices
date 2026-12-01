package com.foodorder.merchant.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public record SettlementAdjustmentDTO(
        @NotNull @Positive Long merchantId,
        @NotNull @Positive Long orderId,
        @NotBlank @Size(max = 64) String afterSaleNo,
        @NotBlank @Size(max = 100) String requestNo,
        @NotBlank @Size(max = 64) String ruleVersion,
        @NotNull @DecimalMin("0") BigDecimal baseline,
        @NotNull @DecimalMin("0") BigDecimal userRefund,
        @NotNull @DecimalMin("0") BigDecimal platformSubsidyWithdrawal,
        @DecimalMin("0") BigDecimal goodsRefundBase) {
    public SettlementAdjustmentDTO(
            Long merchantId,
            Long orderId,
            String afterSaleNo,
            String requestNo,
            String ruleVersion,
            BigDecimal baseline,
            BigDecimal userRefund,
            BigDecimal platformSubsidyWithdrawal) {
        this(
                merchantId,
                orderId,
                afterSaleNo,
                requestNo,
                ruleVersion,
                baseline,
                userRefund,
                platformSubsidyWithdrawal,
                null);
    }
}
