package com.foodorder.aichat.assistant.tool.refund;

import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class RefundEligibilityRequest {
    @NotNull
    private Long orderId;

}
