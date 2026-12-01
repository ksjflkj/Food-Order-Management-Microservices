package com.foodorder.order.dto;

import com.foodorder.common.constant.RefundReasonCode;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class AssistantRefundPreviewRequest {
    @NotNull
    private RefundReasonCode reasonCode;

    @Size(max = 120)
    private String details;

}
