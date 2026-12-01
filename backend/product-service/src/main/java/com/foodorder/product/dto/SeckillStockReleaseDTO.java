package com.foodorder.product.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class SeckillStockReleaseDTO {
    @NotBlank(message = "releaseNo must not be blank")
    @Size(max = 100, message = "releaseNo must not exceed 100 characters")
    private String releaseNo;

    @NotBlank(message = "releaseType must not be blank")
    @Size(max = 20, message = "releaseType must not exceed 20 characters")
    private String releaseType;

    @NotNull(message = "quantity must not be null")
    @PositiveOrZero(message = "quantity must not be negative")
    private Integer quantity;

}