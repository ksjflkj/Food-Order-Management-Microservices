package com.foodorder.order.dto;

import com.foodorder.order.constant.AssistantCartOperation;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class AssistantCartMutationRequest {
    @NotBlank
    @Size(max = 64)
    private String actionId;

    @NotNull
    private AssistantCartOperation operation;

    @Positive
    private Long cartItemId;

    @Positive
    private Long dishId;

    @Positive
    private Long skuId;

    @Size(max = 200)
    private String selectedSpecs;

    @NotNull
    @PositiveOrZero
    private Integer expectedQuantity;

    @NotNull
    @PositiveOrZero
    private Integer targetQuantity;

}
