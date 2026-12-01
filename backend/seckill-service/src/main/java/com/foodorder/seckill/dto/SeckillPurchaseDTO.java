package com.foodorder.seckill.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public record SeckillPurchaseDTO(
        @NotNull @Positive Long addressId,
        @NotBlank @Size(max = 50) String contactName,
        @NotBlank @Pattern(regexp = "^1[3-9]\\d{9}$") String contactPhone,
        @NotBlank @Size(max = 255) String deliveryAddress,
        @Size(max = 200) String remark) {
}
