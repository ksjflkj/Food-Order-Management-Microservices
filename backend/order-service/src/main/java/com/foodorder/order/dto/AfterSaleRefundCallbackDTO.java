package com.foodorder.order.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public record AfterSaleRefundCallbackDTO(
        @NotBlank @Size(max = 64) String afterSaleNo,
        @NotBlank @Size(max = 64) String refundNo,
        @NotBlank @Size(max = 100) String requestNo,
        @NotBlank @Size(max = 64) String payNo,
        @NotNull @Positive Integer payAttempt,
        @NotNull @DecimalMin(value = "0", inclusive = false) BigDecimal amount) {}
