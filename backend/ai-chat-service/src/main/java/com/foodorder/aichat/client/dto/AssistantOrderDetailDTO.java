package com.foodorder.aichat.client.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public record AssistantOrderDetailDTO(
        Long id,
        String orderNo,
        Long merchantId,
        String merchantName,
        BigDecimal totalAmount,
        BigDecimal originalAmount,
        BigDecimal discountAmount,
        String status,
        String sourceType,
        LocalDateTime expireTime,
        String remark,
        String maskedContactName,
        String maskedContactPhone,
        String deliveryAreaSummary,
        String refundStatus,
        String refundOriginStatus,
        String refundMode,
        String refundReason,
        LocalDateTime refundTime,
        String refundRejectReason,
        LocalDateTime readyTime,
        LocalDateTime completedTime,
        LocalDateTime afterSalesDeadline,
        boolean canCancel,
        boolean canApplyRefund,
        boolean canConfirmReceived,
        boolean canEscalate,
        boolean canReview,
        LocalDateTime createTime,
        List<Item> items
, FulfillmentSummaryDTO fulfillment
) {
    public AssistantOrderDetailDTO(Long id,
        String orderNo,
        Long merchantId,
        String merchantName,
        BigDecimal totalAmount,
        BigDecimal originalAmount,
        BigDecimal discountAmount,
        String status,
        String sourceType,
        LocalDateTime expireTime,
        String remark,
        String maskedContactName,
        String maskedContactPhone,
        String deliveryAreaSummary,
        String refundStatus,
        String refundOriginStatus,
        String refundMode,
        String refundReason,
        LocalDateTime refundTime,
        String refundRejectReason,
        LocalDateTime readyTime,
        LocalDateTime completedTime,
        LocalDateTime afterSalesDeadline,
        boolean canCancel,
        boolean canApplyRefund,
        boolean canConfirmReceived,
        boolean canEscalate,
        boolean canReview,
        LocalDateTime createTime,
        List<Item> items) {
        this(id, orderNo, merchantId, merchantName, totalAmount, originalAmount, discountAmount, status, sourceType, expireTime, remark, maskedContactName, maskedContactPhone, deliveryAreaSummary, refundStatus, refundOriginStatus, refundMode, refundReason, refundTime, refundRejectReason, readyTime, completedTime, afterSalesDeadline, canCancel, canApplyRefund, canConfirmReceived, canEscalate, canReview, createTime, items, null);
    }

    public record Item(
            Long dishId,
            Long skuId,
            String dishName,
            String skuName,
            BigDecimal price,
            Integer quantity,
            BigDecimal amount,
            String selectedSpecs
    ) {
    }
}
