package com.foodorder.merchant.vo;

import java.math.BigDecimal;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class MerchantAccountVO {
    private MerchantWithdrawalOverviewVO withdrawalOverview;
    private Long merchantId;
    private BigDecimal availableBalance = BigDecimal.ZERO;
    private BigDecimal pendingBalance = BigDecimal.ZERO;
    private BigDecimal settledAmount = BigDecimal.ZERO;
    private BigDecimal withdrawnAmount = BigDecimal.ZERO;
    private BigDecimal afterSaleFrozenAmount = BigDecimal.ZERO;
    private BigDecimal receivableAmount = BigDecimal.ZERO;
    private BigDecimal pendingSettlementBalance = BigDecimal.ZERO;

}
