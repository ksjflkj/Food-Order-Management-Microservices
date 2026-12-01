package com.foodorder.aichat.assistant.tool.read;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class OrderDetailRequest {
    @NotNull
    @Positive
    private Long orderId;

}
