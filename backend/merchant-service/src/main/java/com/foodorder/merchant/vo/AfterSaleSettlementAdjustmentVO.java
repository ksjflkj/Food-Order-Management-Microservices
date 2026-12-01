package com.foodorder.merchant.vo;

import lombok.Getter;
import lombok.Setter;
import java.time.LocalDateTime;

@Getter @Setter
public class AfterSaleSettlementAdjustmentVO {
    private Long id;
    private String afterSaleNo;
    private Long orderId;
    private Long userRefundCents;
    private Long subsidyWithdrawalCents;
    private Long adjustmentCents;
    private Long availableDebitCents;
    private Long frozenConsumedCents;
    private Long debtAddedCents;
    private Long remainingDebtCents;
    private Boolean beforeBaseline;
    private LocalDateTime createTime;
}
