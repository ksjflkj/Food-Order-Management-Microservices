package com.foodorder.merchant.dto;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

@Getter
@Setter
public class MerchantWithdrawReconciliationDTO {
    @NotBlank
    @Size(max = 80)
    private String requestNo;

    @NotNull
    @Min(0)
    private Long expectedVersion;

    @NotBlank
    @Size(max = 200)
    private String reason;

    @Size(max = 100)
    private String batchRef;

    @Size(max = 200)
    private String backupRestoreRef;

    private Long originalApplyRecordId;
    private Long originalSuccessRecordId;
    private Long originalSuccessLedgerId;
    private Boolean allowPreJournalSource;
    private Long expectedAccountVersion;
    private Long expectedPayoutVersion;
    private Long expectedEvidenceVersion;
    private Boolean accept;
    private Long exceptionId;
    private Long evidenceId;

    @Size(max = 30)
    private String evidenceType;

    @Size(max = 30)
    private String claim;

    @Size(max = 30)
    private String channelResult;

    @Size(max = 80)
    private String channel;

    @Size(max = 100)
    private String payerAccountRef;

    @Size(max = 150)
    private String channelTransactionNo;

    @Digits(integer = 8, fraction = 2)
    private BigDecimal amount;

    @Size(max = 3)
    private String currency;

    @Size(max = 64)
    private String recipientDigest;

    private OffsetDateTime paidTime;

    @Size(max = 200)
    private String sourceRef;

    private Boolean confirmedNoUnresolvedPayment;
}
