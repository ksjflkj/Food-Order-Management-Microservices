package com.foodorder.seckill.dto;

import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class SeckillTransitionDTO {
    @NotNull
    private Integer version;

}
