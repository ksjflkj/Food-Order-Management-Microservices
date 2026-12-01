package com.foodorder.seckill.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class SeckillActivityQueryDTO {
    @Min(1)
    private Long current = 1L;
    @Min(1)
    @Max(100)
    private Long size = 10L;
    private String status;
    private Long merchantId;
    @Size(max = 100)
    private String dishName;
    private LocalDateTime startFrom;
    private LocalDateTime startTo;

}
