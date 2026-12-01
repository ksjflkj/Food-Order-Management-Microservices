package com.foodorder.payment.vo;

import java.time.LocalDateTime;

public record RefundReconciliationVO(
        Long refundId,
        Long orderId,
        String afterSaleNo,
        String payNo,
        Integer payAttempt,
        Long paymentCents,
        Long walletCents,
        Long orderCents,
        Long paymentCumulativeCents,
        Long orderCumulativeCents,
        String verdict,
        String detail,
        LocalDateTime checkedTime) {}
