package com.foodorder.order.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record AfterSaleActionCommand(
        @NotBlank @Pattern(regexp = "[A-Za-z0-9_-]{1,64}") String requestNo,
        @NotNull @Min(0) Long expectedVersion,
        @NotNull @Min(0) Long expectedAfterSaleVersion,
        @NotNull @Min(0) Long expectedFulfillmentVersion,
        @Size(max = 120) String reason,
        @Min(0) Long expectedHandlingVersion) {
    public AfterSaleActionCommand(
            String requestNo,
            Long expectedVersion,
            Long expectedAfterSaleVersion,
            Long expectedFulfillmentVersion,
            String reason) {
        this(
                requestNo,
                expectedVersion,
                expectedAfterSaleVersion,
                expectedFulfillmentVersion,
                reason,
                null);
    }
}
