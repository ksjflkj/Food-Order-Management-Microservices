package com.foodorder.order.dto;

import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class OrderWorkloadAggregateDTO {
    private Long todayOrderCount = 0L;
    private Long pendingAcceptanceCount = 0L;
    private Long preparingCount = 0L;
    private Long readyCount = 0L;
    private Long refundReviewCount = 0L;
    private LocalDateTime oldestPendingTime;

}
