package com.foodorder.aichat.client.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public record AdminAssistantWithdrawQueueDTO(
        long total,
        BigDecimal pendingAmount,
        LocalDateTime oldestApplicationTime,
        LocalDateTime queriedAt,
        List<Item> items,
        WithdrawalOverviewDTO withdrawalOverview
) {
    public AdminAssistantWithdrawQueueDTO(long total,BigDecimal pendingAmount,LocalDateTime oldestApplicationTime,
            LocalDateTime queriedAt,List<Item> items) {
        this(total,pendingAmount,oldestApplicationTime,queriedAt,items,null);
    }
    public AdminAssistantWithdrawQueueDTO {
        pendingAmount = pendingAmount == null ? BigDecimal.ZERO : pendingAmount;
        items = items == null ? List.of() : List.copyOf(items);
    }

    public record Item(Long withdrawId, Long merchantId, String merchantName, BigDecimal amount,
                       String status, LocalDateTime createdAt) {}
}
