package com.foodorder.order.dto;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class AssistantOrderPreviewRequest {
    @Pattern(regexp = "DELIVERY", message = "助手新计价当前仅支持配送")
    private String fulfillmentMode;
    @NotNull
    @Positive
    private Long addressId;

    @Positive
    private Long couponId;

    @Size(max = 200)
    private String remark;

}
