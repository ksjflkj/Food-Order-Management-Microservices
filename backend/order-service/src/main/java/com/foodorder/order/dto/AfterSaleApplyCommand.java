package com.foodorder.order.dto;

import com.foodorder.common.constant.RefundReasonCode;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.util.List;

public record AfterSaleApplyCommand(
        @NotBlank @Pattern(regexp = "[A-Za-z0-9_-]{1,64}") String requestNo,
        @NotNull @Min(0) Long expectedVersion,
        @NotNull @Min(0) Long expectedFulfillmentVersion,
        @NotNull @Size(max = 100) List<@Valid ItemQuantity> items,
        @NotNull @DecimalMin("0") @Digits(integer = 8, fraction = 2) BigDecimal packagingRefund,
        @NotNull @DecimalMin("0") @Digits(integer = 8, fraction = 2) BigDecimal deliveryRefund,
        @NotNull RefundReasonCode reasonCode,
        @Size(max = 120) String reasonDetails,
        @NotNull @Size(max = 5) List<@Positive Long> evidenceFileIds,
        @Size(max = 64) String previewDigest) {
    public record ItemQuantity(@NotNull @Positive Long orderItemId, @Min(1) int quantity) {}
}
