package com.foodorder.seckill.client.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class SeckillStockReserveRequestDTO {
    @NotBlank(message = "reservationNo must not be blank")
    @Size(max = 80, message = "reservationNo must not exceed 80 characters")
    private String reservationNo;

    @NotNull(message = "activityId must not be null")
    @Positive(message = "activityId must be positive")
    private Long activityId;

    @NotNull(message = "dishId must not be null")
    @Positive(message = "dishId must be positive")
    private Long dishId;

    @NotNull(message = "quantity must not be null")
    @Positive(message = "quantity must be positive")
    private Integer quantity;

}
