package com.foodorder.order.dto;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class AssistantOrderCreateRequest extends AssistantOrderPreviewRequest {
    @Pattern(regexp = "Q[a-f0-9]{32}")
    private String quoteNo;

    @AssertTrue(message = "助手新计价必须同时携带模式和报价号")
    public boolean hasQuotedPricing() { return getFulfillmentMode() == null ? quoteNo == null : quoteNo != null; }
    @NotBlank
    @Size(max = 64)
    private String actionId;

    @NotBlank
    @Pattern(regexp = "[0-9a-f]{64}")
    private String previewVersion;

    @NotNull
    @PositiveOrZero
    private BigDecimal expectedPayableAmount;

}
