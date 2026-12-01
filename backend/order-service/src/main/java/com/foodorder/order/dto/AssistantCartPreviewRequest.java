package com.foodorder.order.dto;

import com.foodorder.order.constant.AssistantCartOperation;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class AssistantCartPreviewRequest {
    @NotNull
    private AssistantCartOperation operation;

    @Positive
    private Long cartItemId;

    @Positive
    private Long dishId;

    @Positive
    private Long skuId;

    @Positive
    private Integer quantity;

    @Size(max = 200)
    private String selectedSpecs;

}
