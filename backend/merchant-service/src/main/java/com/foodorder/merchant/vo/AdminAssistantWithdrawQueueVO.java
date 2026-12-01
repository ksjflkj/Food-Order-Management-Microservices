package com.foodorder.merchant.vo;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public record AdminAssistantWithdrawQueueVO(
        long total,
        BigDecimal pendingAmount,
        LocalDateTime oldestApplicationTime,
        LocalDateTime queriedAt,
        List<Item> items,
        MerchantWithdrawalOverviewVO withdrawalOverview
) {
    public AdminAssistantWithdrawQueueVO(long total,BigDecimal pendingAmount,LocalDateTime oldestApplicationTime,
            LocalDateTime queriedAt,List<Item> items) {
        this(total,pendingAmount,oldestApplicationTime,queriedAt,items,null);
    }
    public AdminAssistantWithdrawQueueVO {
        pendingAmount = pendingAmount == null ? BigDecimal.ZERO : pendingAmount;
        items = items == null ? List.of() : List.copyOf(items);
    }

    public record Item(
            Long withdrawId,
            Long merchantId,
            String merchantName,
            BigDecimal amount,
            String status,
            LocalDateTime createdAt
    ) {
    }
}
