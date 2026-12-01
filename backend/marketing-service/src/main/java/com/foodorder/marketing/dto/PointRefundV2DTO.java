package com.foodorder.marketing.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public record PointRefundV2DTO(
        @NotNull @Positive Long userId,
        @NotNull @Positive Long orderId,
        @NotBlank @Size(max = 64) String afterSaleNo,
        @NotBlank @Size(max = 100) String requestNo,
        @NotNull @DecimalMin("0") BigDecimal goodsPaid,
        @NotNull @DecimalMin("0") BigDecimal goodsRefund) {}
