package com.foodorder.aichat.assistant.tool.cart;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class UpdateCartRequest {
    @NotNull
    @Positive
    private Long cartItemId;

    @NotNull
    @Min(1)
    @Max(99)
    private Integer quantity;

}
