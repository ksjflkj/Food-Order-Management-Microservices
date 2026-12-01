package com.foodorder.order.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;

public record EvidenceUploadCommand(
        @NotNull @Positive Long orderId,
        @NotBlank @Pattern(regexp = "[A-Za-z0-9_-]{1,64}") String requestNo,
        @NotBlank String contentType,
        @NotNull @Min(1) @Max(5242880) Long byteSize,
        @NotBlank @Pattern(regexp = "[a-f0-9]{64}") String contentSha256) {}
