package com.foodorder.order.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public record FulfillmentResolutionInput(
        @NotNull @Pattern(regexp = "PICKUP_CASE|ISSUE|DELAY") String targetType,
        @NotNull @Positive Long targetId,
        @NotNull @PositiveOrZero Long expectedVersion,
        @Positive Long afterSaleId,
        @PositiveOrZero Long expectedAccountVersion,
        @Pattern(regexp = "[a-f0-9]{64}") String previewDigest,
        @DecimalMin("0.01") @Digits(integer = 8, fraction = 2) BigDecimal compensationAmount,
        @Pattern(regexp = "UNDETERMINED|MERCHANT|PLATFORM") String borneBy,
        @Pattern(regexp = "REQUESTED|UNDER_REVIEW|DECLINED|REFERRED") String compensationStatus,
        @Size(max = 500) String basis) {}
