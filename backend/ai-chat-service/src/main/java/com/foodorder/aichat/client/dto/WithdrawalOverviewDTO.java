package com.foodorder.aichat.client.dto;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.Map;

/** 只读、无账号或凭证的逐提现聚合；队列可重叠。 */
public record WithdrawalOverviewDTO(Map<String,Bucket> queues,BigDecimal attributedHoldAmount,OffsetDateTime queriedAt) {
    public record Bucket(long count,BigDecimal amount) {}
}
