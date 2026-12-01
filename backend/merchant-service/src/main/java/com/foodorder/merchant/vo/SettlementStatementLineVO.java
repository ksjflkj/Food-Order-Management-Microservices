package com.foodorder.merchant.vo;

import java.time.LocalDateTime;

public record SettlementStatementLineVO(
        long ledgerId,
        Long orderId,
        Long originStatementId,
        String eventType,
        long pendingDelta,
        long availableDelta,
        long afterSaleDelta,
        long withdrawHoldDelta,
        long debtDelta,
        long withdrawnDelta,
        long earnedDelta,
        LocalDateTime createTime,
        Long withdrawId,
        String payoutNo,
        java.time.OffsetDateTime paidTime,
        java.time.OffsetDateTime bookedAt) {
    public SettlementStatementLineVO(
            long ledgerId,
            Long orderId,
            Long originStatementId,
            String eventType,
            long pendingDelta,
            long availableDelta,
            long afterSaleDelta,
            long withdrawHoldDelta,
            long debtDelta,
            long withdrawnDelta,
            long earnedDelta,
            LocalDateTime createTime) {
        this(
                ledgerId,
                orderId,
                originStatementId,
                eventType,
                pendingDelta,
                availableDelta,
                afterSaleDelta,
                withdrawHoldDelta,
                debtDelta,
                withdrawnDelta,
                earnedDelta,
                createTime,
                null,
                null,
                null,
                createTime == null ? null : createTime.atOffset(java.time.ZoneOffset.UTC));
    }
}
