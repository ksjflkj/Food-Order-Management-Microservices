package com.foodorder.marketing.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import java.math.BigDecimal;

public record CouponSnapshotUseDTO(
        @NotNull @Positive Long userId, @NotNull @Positive Long couponId, @NotNull @Positive Long orderId,
        @NotNull @Positive Long merchantId,
        @NotNull @DecimalMin("0.00") @Digits(integer = 8, fraction = 2) BigDecimal orderAmount,
        @NotNull @DecimalMin("0.00") @Digits(integer = 8, fraction = 2) BigDecimal discountBudget,
        @NotBlank @Pattern(regexp = "[a-f0-9]{64}") String expectedRuleDigest) { }
