package com.foodorder.seckill.client.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record OrderSeckillMaterializeRequestDTO(
        @NotBlank @Size(max = 50) String seckillNo,
        @NotNull @Positive Long activityId,
        @NotNull LocalDateTime activityEndTime,
        @NotNull @Positive Long userId,
        @NotNull @Positive Long merchantId,
        @NotNull @Positive Long dishId,
        @NotBlank @Size(max = 100) String merchantName,
        @NotBlank @Size(max = 100) String dishName,
        @Size(max = 500) String dishImage,
        @NotNull @Positive Integer quantity,
        @NotNull @Positive BigDecimal originalPrice,
        @NotNull @Positive BigDecimal seckillPrice,
        @NotNull @Positive BigDecimal amount,
        @NotNull @Positive Long addressId,
        @NotBlank @Size(max = 50) String contactName,
        @NotBlank @Size(max = 20) String contactPhone,
        @NotBlank @Size(max = 255) String deliveryAddress,
        @Size(max = 200) String remark
) {
    private static final LocalDateTime LEGACY_ACTIVITY_END_TIME =
            LocalDateTime.of(9999, 12, 31, 0, 0);

    public OrderSeckillMaterializeRequestDTO(
            String seckillNo, Long activityId, Long userId, Long merchantId,
            Long dishId, String merchantName, String dishName, String dishImage,
            Integer quantity, BigDecimal originalPrice, BigDecimal seckillPrice,
            BigDecimal amount, Long addressId, String contactName,
            String contactPhone, String deliveryAddress, String remark) {
        this(seckillNo, activityId, LEGACY_ACTIVITY_END_TIME, userId, merchantId, dishId,
                merchantName, dishName, dishImage, quantity, originalPrice,
                seckillPrice, amount, addressId, contactName, contactPhone,
                deliveryAddress, remark);
    }
}
