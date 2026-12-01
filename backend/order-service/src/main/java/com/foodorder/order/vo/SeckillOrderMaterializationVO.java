package com.foodorder.order.vo;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record SeckillOrderMaterializationVO(
        @NotNull @Positive Long orderId,
        @NotBlank @Size(max = 50) String orderNo,
        @NotNull @Positive BigDecimal totalAmount,
        @NotBlank String status,
        @NotNull LocalDateTime expireTime
) {
}
