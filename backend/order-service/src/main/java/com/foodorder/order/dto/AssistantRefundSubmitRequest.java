package com.foodorder.order.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class AssistantRefundSubmitRequest extends AssistantRefundPreviewRequest {
    @NotBlank
    @Size(max = 64)
    private String actionId;

    @NotBlank
    @Pattern(regexp = "[0-9a-f]{64}")
    private String previewVersion;

}
