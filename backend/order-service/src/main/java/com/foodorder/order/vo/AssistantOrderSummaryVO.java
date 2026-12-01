package com.foodorder.order.vo;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record AssistantOrderSummaryVO(
        Long id,
        String orderNo,
        Long merchantId,
        String merchantName,
        BigDecimal totalAmount,
        String status,
        String refundStatus,
        String refundMode,
        LocalDateTime expireTime,
        LocalDateTime afterSalesDeadline,
        boolean canCancel,
        boolean canApplyRefund,
        boolean canConfirmReceived,
        boolean canEscalate,
        boolean canReview,
        LocalDateTime createTime
) {
    public static AssistantOrderSummaryVO from(OrderListVO order) {
        return new AssistantOrderSummaryVO(
                order.getId(),
                order.getOrderNo(),
                order.getMerchantId(),
                order.getMerchantName(),
                order.getTotalAmount(),
                order.getStatus(),
                order.getRefundStatus(),
                order.getRefundMode(),
                order.getExpireTime(),
                order.getAfterSalesDeadline(),
                order.isCanCancel(),
                order.isCanApplyRefund(),
                order.isCanConfirmReceived(),
                order.isCanEscalate(),
                order.isCanReview(),
                order.getCreateTime()
        );
    }
}
