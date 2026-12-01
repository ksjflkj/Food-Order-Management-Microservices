package com.foodorder.merchant.mapper.projection;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class AdminAssistantWithdrawAggregate {
    private Long pendingCount = 0L;
    private BigDecimal pendingAmount = BigDecimal.ZERO;
    private LocalDateTime oldestApplicationTime;
}
