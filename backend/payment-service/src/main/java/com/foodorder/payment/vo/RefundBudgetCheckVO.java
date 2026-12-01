package com.foodorder.payment.vo;

public record RefundBudgetCheckVO(
        Long budgetId,
        String payNo,
        Integer payAttempt,
        long paidCents,
        long refundedCents,
        long reservedCents,
        long recordedRefundedCents,
        long recordedReservedCents,
        long amountMismatchCount,
        long stateMismatchCount,
        boolean balanced) {}
