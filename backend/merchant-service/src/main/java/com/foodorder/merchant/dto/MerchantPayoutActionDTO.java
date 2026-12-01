package com.foodorder.merchant.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class MerchantPayoutActionDTO {
    @NotBlank
    @Size(max = 80)
    private String requestNo;

    @NotNull
    @Min(0)
    private Long expectedVersion;

    @NotBlank
    @Size(max = 80)
    private String payoutNo;

    @NotBlank
    @Size(max = 200)
    private String reason;

    @Size(max = 80)
    private String channel;

    @Size(max = 100)
    private String payerAccountRef;

    private Boolean confirmedNoExternalPayment;
    private Boolean checkedOriginalPayout;
}
