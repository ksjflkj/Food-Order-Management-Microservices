package com.foodorder.seckill.dto;

import jakarta.validation.constraints.NotNull;
import com.foodorder.seckill.validation.NormalizedReason;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class SeckillReviewDTO {
    @NotNull
    private Integer version;

    @NormalizedReason(max = 500)
    @NormalizedReason(max = 500, required = true, groups = RequiredReason.class,
            message = "驳回或终止原因不能为空且不能超过500字")
    private String reason;

    public interface RequiredReason {
    }

}
