package com.foodorder.seckill.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class SeckillActivitySaveDTO {
    @NotNull
    private Long merchantId;

    @NotNull
    private Long dishId;

    @NotBlank
    @Size(max = 100)
    private String title;

    @NotNull
    @DecimalMin("0.01")
    private BigDecimal seckillPrice;

    @NotNull
    @Min(1)
    private Integer totalStock;

    @NotNull
    private LocalDateTime startTime;

    @NotNull
    private LocalDateTime endTime;

    private Integer version;

}
