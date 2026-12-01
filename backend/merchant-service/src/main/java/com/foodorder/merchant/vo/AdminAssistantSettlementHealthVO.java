package com.foodorder.merchant.vo;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public record AdminAssistantSettlementHealthVO(
        BigDecimal totalAvailableBalance,
        BigDecimal totalPendingBalance,
        BigDecimal totalSettledAmount,
        BigDecimal totalWithdrawnAmount,
        long pendingWithdrawCount,
        BigDecimal pendingWithdrawAmount,
        long approvedWithdrawCount,
        BigDecimal approvedWithdrawAmount,
        long rejectedWithdrawCount,
        BigDecimal todaySettlementAmount,
        BigDecimal todayRefundAmount,
        LocalDateTime queriedAt,
        List<Record> recentRecords,
        MerchantWithdrawalOverviewVO withdrawalOverview
) {
    public AdminAssistantSettlementHealthVO(BigDecimal available,BigDecimal pending,BigDecimal settled,BigDecimal withdrawn,
            long pendingCount,BigDecimal pendingAmount,long approvedCount,BigDecimal approvedAmount,long rejectedCount,
            BigDecimal todaySettlement,BigDecimal todayRefund,LocalDateTime queriedAt,List<Record> records) {
        this(available,pending,settled,withdrawn,pendingCount,pendingAmount,approvedCount,approvedAmount,rejectedCount,
                todaySettlement,todayRefund,queriedAt,records,null);
    }
    public AdminAssistantSettlementHealthVO {
        totalAvailableBalance = zero(totalAvailableBalance);
        totalPendingBalance = zero(totalPendingBalance);
        totalSettledAmount = zero(totalSettledAmount);
        totalWithdrawnAmount = zero(totalWithdrawnAmount);
        pendingWithdrawAmount = zero(pendingWithdrawAmount);
        approvedWithdrawAmount = zero(approvedWithdrawAmount);
        todaySettlementAmount = zero(todaySettlementAmount);
        todayRefundAmount = zero(todayRefundAmount);
        recentRecords = recentRecords == null ? List.of() : List.copyOf(recentRecords);
    }

    private static BigDecimal zero(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }

    public record Record(
            Long id,
            Long merchantId,
            String merchantName,
            String type,
            BigDecimal amount,
            LocalDateTime createdAt
    ) {
    }
}
