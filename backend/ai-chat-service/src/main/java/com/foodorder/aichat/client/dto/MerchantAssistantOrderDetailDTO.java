package com.foodorder.aichat.client.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public record MerchantAssistantOrderDetailDTO(
        Long id,
        String orderNo,
        Long merchantId,
        String merchantName,
        BigDecimal originalAmount,
        BigDecimal discountAmount,
        BigDecimal totalAmount,
        String status,
        String refundStatus,
        String refundOriginStatus,
        String refundMode,
        String sourceType,
        String refundReasonSummary,
        LocalDateTime refundTime,
        String refundRejectReasonSummary,
        LocalDateTime readyTime,
        LocalDateTime completedTime,
        LocalDateTime createTime,
        List<Item> items
, FulfillmentSummaryDTO fulfillment
) {
    public MerchantAssistantOrderDetailDTO(Long id,
        String orderNo,
        Long merchantId,
        String merchantName,
        BigDecimal originalAmount,
        BigDecimal discountAmount,
        BigDecimal totalAmount,
        String status,
        String refundStatus,
        String refundOriginStatus,
        String refundMode,
        String sourceType,
        String refundReasonSummary,
        LocalDateTime refundTime,
        String refundRejectReasonSummary,
        LocalDateTime readyTime,
        LocalDateTime completedTime,
        LocalDateTime createTime,
        List<Item> items) {
        this(id, orderNo, merchantId, merchantName, originalAmount, discountAmount, totalAmount, status, refundStatus, refundOriginStatus, refundMode, sourceType, refundReasonSummary, refundTime, refundRejectReasonSummary, readyTime, completedTime, createTime, items, null);
    }

    public record Item(
            Long dishId,
            Long skuId,
            String dishName,
            String skuName,
            BigDecimal price,
            Integer quantity,
            BigDecimal amount
    ) {
    }
}
