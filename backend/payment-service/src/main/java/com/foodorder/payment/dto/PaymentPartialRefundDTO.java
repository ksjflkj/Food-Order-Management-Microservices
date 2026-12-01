package com.foodorder.payment.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;

@Getter
@Setter
public class PaymentPartialRefundDTO {
    @NotNull private Long orderId;
    @NotBlank @Size(max = 64) private String payNo;
    @NotNull @Min(1) private Integer payAttempt;
    @NotBlank @Size(max = 64) private String afterSaleNo;
    @NotBlank @Pattern(regexp = "ASV2_[A-Za-z0-9_-]{1,95}") private String requestNo;
    @NotNull @DecimalMin("0.01") @Digits(integer = 10, fraction = 2) private BigDecimal amount;
    @Size(max = 255) private String reason;
}
