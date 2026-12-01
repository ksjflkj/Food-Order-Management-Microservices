package com.foodorder.seckill.client.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class ProductSeckillConsumptionDTO {
    @NotBlank(message = "seckillNo must not be blank")
    @Size(max = 50, message = "seckillNo must not exceed 50 characters")
    private String seckillNo;

    @NotNull(message = "quantity must not be null")
    @Positive(message = "quantity must be positive")
    private Integer quantity;

    @Positive(message = "orderId must be positive")
    private Long orderId;

}
