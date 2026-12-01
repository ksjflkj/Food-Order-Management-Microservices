package com.foodorder.seckill.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public record SeckillOrderReleaseDTO(
        @NotNull @Positive Long orderId,
        @NotBlank @Size(max = 100) String releaseNo,
        @NotBlank @Size(max = 50) String reason) {
}
