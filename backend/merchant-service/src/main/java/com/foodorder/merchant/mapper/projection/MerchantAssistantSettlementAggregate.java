package com.foodorder.merchant.mapper.projection;

import java.math.BigDecimal;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class MerchantAssistantSettlementAggregate {
    private BigDecimal availableBalance;
    private BigDecimal pendingBalance;
    private BigDecimal settledAmount;
    private BigDecimal withdrawnAmount;
    private BigDecimal periodSettlementAmount;
    private BigDecimal periodRefundAmount;
    private BigDecimal periodWithdrawnAmount;
    private Long pendingWithdrawCount;
    private BigDecimal pendingWithdrawAmount;

}
