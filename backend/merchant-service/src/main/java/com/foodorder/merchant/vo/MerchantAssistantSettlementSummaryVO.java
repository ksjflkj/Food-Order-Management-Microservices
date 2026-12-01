package com.foodorder.merchant.vo;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class MerchantAssistantSettlementSummaryVO {
    private MerchantWithdrawalOverviewVO withdrawalOverview;
    private Integer days;
    private LocalDateTime periodStart;
    private LocalDateTime queriedAt;
    private Integer merchantCount = 0;
    private BigDecimal availableBalance = BigDecimal.ZERO;
    private BigDecimal pendingBalance = BigDecimal.ZERO;
    private BigDecimal pendingSettlementBalance = BigDecimal.ZERO;
    private BigDecimal afterSaleFrozenAmount = BigDecimal.ZERO;
    private BigDecimal receivableAmount = BigDecimal.ZERO;
    private BigDecimal settledAmount = BigDecimal.ZERO;
    private BigDecimal withdrawnAmount = BigDecimal.ZERO;
    private BigDecimal periodSettlementAmount = BigDecimal.ZERO;
    private BigDecimal periodRefundAmount = BigDecimal.ZERO;
    private BigDecimal periodWithdrawnAmount = BigDecimal.ZERO;
    private Long pendingWithdrawCount = 0L;
    private BigDecimal pendingWithdrawAmount = BigDecimal.ZERO;
    private List<MerchantAssistantSettlementRecordVO> recentRecords = List.of();

    public void setRecentRecords(List<MerchantAssistantSettlementRecordVO> recentRecords) {
        this.recentRecords = recentRecords == null ? List.of() : List.copyOf(recentRecords);
    }
}
