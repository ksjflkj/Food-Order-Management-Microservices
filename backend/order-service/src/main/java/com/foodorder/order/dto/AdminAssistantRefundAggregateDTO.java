package com.foodorder.order.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class AdminAssistantRefundAggregateDTO {
    private Long total = 0L;
    private Long pendingCount = 0L;
    private Long rejectedCount = 0L;
    private Long arbitratingCount = 0L;
    private Long processingCount = 0L;
    private Long refundedCount = 0L;
    private BigDecimal pendingAmount = BigDecimal.ZERO;
    private LocalDateTime oldestPendingTime;
}
