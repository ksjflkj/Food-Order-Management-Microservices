package com.foodorder.payment.client.dto;

import java.math.BigDecimal;

public record AfterSaleRefundFactDTO(
        Long orderId,
        Long userId,
        String afterSaleNo,
        String paymentRequestNo,
        String payNo,
        Integer payAttempt,
        String refundNo,
        String status,
        BigDecimal userRefund,
        Long cumulativeRefundCents) {}
