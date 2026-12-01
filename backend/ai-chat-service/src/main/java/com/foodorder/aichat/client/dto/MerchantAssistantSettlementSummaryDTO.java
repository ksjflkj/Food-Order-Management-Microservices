package com.foodorder.aichat.client.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public record MerchantAssistantSettlementSummaryDTO(
        Integer days,
        LocalDateTime periodStart,
        LocalDateTime queriedAt,
        Integer merchantCount,
        BigDecimal availableBalance,
        BigDecimal pendingBalance,
        BigDecimal settledAmount,
        BigDecimal withdrawnAmount,
        BigDecimal periodSettlementAmount,
        BigDecimal periodRefundAmount,
        BigDecimal periodWithdrawnAmount,
        Long pendingWithdrawCount,
        BigDecimal pendingWithdrawAmount,
        List<Record> recentRecords,
        BigDecimal pendingSettlementBalance,
        BigDecimal afterSaleFrozenAmount,
        BigDecimal receivableAmount,
        WithdrawalOverviewDTO withdrawalOverview
) {
    public MerchantAssistantSettlementSummaryDTO(Integer days,LocalDateTime periodStart,LocalDateTime queriedAt,Integer merchantCount,
            BigDecimal availableBalance,BigDecimal pendingBalance,BigDecimal settledAmount,BigDecimal withdrawnAmount,BigDecimal periodSettlementAmount,
            BigDecimal periodRefundAmount,BigDecimal periodWithdrawnAmount,Long pendingWithdrawCount,BigDecimal pendingWithdrawAmount,List<Record> recentRecords,
            BigDecimal pendingSettlementBalance,BigDecimal afterSaleFrozenAmount,BigDecimal receivableAmount) {
        this(days,periodStart,queriedAt,merchantCount,availableBalance,pendingBalance,settledAmount,withdrawnAmount,periodSettlementAmount,
                periodRefundAmount,periodWithdrawnAmount,pendingWithdrawCount,pendingWithdrawAmount,recentRecords,pendingSettlementBalance,
                afterSaleFrozenAmount,receivableAmount,null);
    }
    public MerchantAssistantSettlementSummaryDTO(Integer days,LocalDateTime periodStart,LocalDateTime queriedAt,Integer merchantCount,
            BigDecimal availableBalance,BigDecimal pendingBalance,BigDecimal settledAmount,BigDecimal withdrawnAmount,BigDecimal periodSettlementAmount,
            BigDecimal periodRefundAmount,BigDecimal periodWithdrawnAmount,Long pendingWithdrawCount,BigDecimal pendingWithdrawAmount,List<Record> recentRecords) {
        this(days,periodStart,queriedAt,merchantCount,availableBalance,pendingBalance,settledAmount,withdrawnAmount,periodSettlementAmount,periodRefundAmount,
                periodWithdrawnAmount,pendingWithdrawCount,pendingWithdrawAmount,recentRecords,BigDecimal.ZERO,BigDecimal.ZERO,BigDecimal.ZERO);
    }
    public record Record(
            Long id,
            Long merchantId,
            String merchantName,
            String type,
            BigDecimal amount,
            LocalDateTime createTime
    ) {
    }
}
