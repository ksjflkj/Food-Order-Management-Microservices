package com.foodorder.payment.vo;

import java.time.LocalDateTime;

public record RefundProtocolVO(
        Long refundId,
        String afterSaleNo,
        String requestNo,
        Long amountCents,
        String status,
        String notifyStatus,
        Integer retryCount,
        LocalDateTime claimUntil,
        LocalDateTime nextRetryTime,
        String lastError,
        LocalDateTime updateTime) {}
