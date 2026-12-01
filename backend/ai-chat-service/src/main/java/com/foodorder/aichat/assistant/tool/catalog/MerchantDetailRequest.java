package com.foodorder.aichat.assistant.tool.catalog;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class MerchantDetailRequest {
    @NotNull
    @Positive
    private Long merchantId;

}
