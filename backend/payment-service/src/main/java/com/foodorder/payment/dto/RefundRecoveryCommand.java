package com.foodorder.payment.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record RefundRecoveryCommand(
        @NotBlank @Pattern(regexp = "[A-Za-z0-9_-]{1,64}") String requestNo,
        @NotNull @Min(0) Integer expectedRetryCount,
        @NotBlank @Size(max = 120) String reason) {}
