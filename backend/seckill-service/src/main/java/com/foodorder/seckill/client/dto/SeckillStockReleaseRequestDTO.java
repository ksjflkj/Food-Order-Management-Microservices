package com.foodorder.seckill.client.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

public record SeckillStockReleaseRequestDTO(
        @NotBlank @Size(max = 100) String releaseNo,
        @NotBlank @Size(max = 20) String releaseType,
        @NotNull @PositiveOrZero Integer quantity) {
}
