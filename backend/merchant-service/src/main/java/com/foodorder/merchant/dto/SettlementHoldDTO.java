package com.foodorder.merchant.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public record SettlementHoldDTO(
        @NotNull @Positive Long merchantId,
        @NotNull @Positive Long orderId,
        @NotBlank @Size(max = 64) String afterSaleNo,
        @NotBlank @Size(max = 100) String requestNo,
        @NotBlank @Size(max = 64) String ruleVersion,
        @NotNull @DecimalMin("0") BigDecimal baseline,
        @NotNull @DecimalMin("0") BigDecimal amount) {}
