package com.foodorder.order.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record AfterSaleHandlingCommand(
        @NotBlank @Pattern(regexp = "[A-Za-z0-9_-]{1,64}") String requestNo,
        @NotNull @Min(0) Long expectedHandlingVersion,
        @Size(max = 120) String reason,
        @Size(max = 120) String source,
        @Min(0) Long expectedAfterSaleVersion) {
    public AfterSaleHandlingCommand(
            String requestNo, Long expectedHandlingVersion, String reason, String source) {
        this(requestNo, expectedHandlingVersion, reason, source, null);
    }
}
