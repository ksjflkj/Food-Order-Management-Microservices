package com.foodorder.merchant.vo;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class MerchantWithdrawVO {
    private Long id;
    private Long merchantId;
    private String requestNo;
    private BigDecimal amount;
    private String accountName;
    private String accountNo;
    private String bankName;
    private String status;
    private String rejectReason;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
    private Integer protocolVersion = 1;
    private Long version;
    private Long reviewActorId;
    private java.time.OffsetDateTime reviewTime;
    private String reviewReason;
    private String payoutNo;
    private String payoutStatus;
    private BigDecimal heldAmount;
    private String paymentExplanation;
    private java.time.OffsetDateTime startedTime;
    private java.time.OffsetDateTime unknownSince;
    private java.time.OffsetDateTime confirmedTime;
    private java.time.OffsetDateTime paidTime;
    private String holdOutcome;
    private Long offsetCents;
    private Long reservedCents;
    private String historyPaymentStatus;
    private Boolean historyReclassified;

}
