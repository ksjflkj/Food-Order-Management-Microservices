package com.foodorder.aichat.assistant.tool.catalog;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class DishDetailRequest {
    @NotNull
    @Positive
    private Long dishId;

}
