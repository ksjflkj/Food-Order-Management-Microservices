package com.foodorder.merchant.vo;

import java.math.BigDecimal;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class AdminSettlementSummaryVO {
    private MerchantWithdrawalOverviewVO withdrawalOverview;
    private BigDecimal totalAvailableBalance = BigDecimal.ZERO;
    private BigDecimal totalPendingBalance = BigDecimal.ZERO;
    private BigDecimal totalPendingSettlementBalance = BigDecimal.ZERO;
    private BigDecimal totalAfterSaleFrozenAmount = BigDecimal.ZERO;
    private BigDecimal totalReceivableAmount = BigDecimal.ZERO;
    private BigDecimal totalSettledAmount = BigDecimal.ZERO;
    private BigDecimal totalWithdrawnAmount = BigDecimal.ZERO;
    private Long pendingWithdrawCount = 0L;
    private BigDecimal pendingWithdrawAmount = BigDecimal.ZERO;
    private Long approvedWithdrawCount = 0L;
    private BigDecimal approvedWithdrawAmount = BigDecimal.ZERO;
    private Long rejectedWithdrawCount = 0L;
    private BigDecimal todaySettlementAmount = BigDecimal.ZERO;
    private BigDecimal todayRefundAmount = BigDecimal.ZERO;

}
