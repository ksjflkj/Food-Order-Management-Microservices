package com.foodorder.merchant.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

@Getter
@Setter
public class MerchantPayoutEvidenceDTO extends MerchantPayoutActionDTO {
    @NotBlank
    @Pattern(regexp = "SUCCESS|FAILURE|UNKNOWN")
    private String claim;

    @NotBlank
    @Pattern(regexp = "PAID|NOT_PAID|UNKNOWN|ACCEPTED|PARTIAL_PAYMENT|RETURNED")
    private String channelResult;

    @Size(max = 150)
    private String channelTransactionNo;

    @NotNull
    @DecimalMin("0")
    @Digits(integer = 8, fraction = 2)
    private BigDecimal amount;

    @NotBlank
    @Pattern(regexp = "[A-Z]{3}")
    private String currency;

    @NotBlank
    @Pattern(regexp = "[a-f0-9]{64}")
    private String recipientDigest;

    private OffsetDateTime paidTime;

    @NotBlank
    @Size(max = 200)
    private String sourceRef;
}
