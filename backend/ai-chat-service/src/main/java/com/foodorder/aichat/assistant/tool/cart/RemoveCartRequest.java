package com.foodorder.aichat.assistant.tool.cart;

import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class RemoveCartRequest {
    @NotNull
    @Positive
    private Long cartItemId;

}
