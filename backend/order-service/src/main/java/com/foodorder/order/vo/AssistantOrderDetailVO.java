package com.foodorder.order.vo;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public record AssistantOrderDetailVO(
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
, FulfillmentSummaryVO fulfillment
) {
    public AssistantOrderDetailVO(Long id,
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

    public AssistantOrderDetailVO {
        items = items == null ? List.of() : List.copyOf(items);
    }

    public static AssistantOrderDetailVO from(OrderDetailVO order) {
        List<Item> safeItems = order.getItems() == null ? List.of() : order.getItems().stream()
                .limit(20)
                .map(Item::from)
                .toList();
        return new AssistantOrderDetailVO(
                order.getId(),
                order.getOrderNo(),
                order.getMerchantId(),
                order.getMerchantName(),
                order.getTotalAmount(),
                order.getOriginalAmount(),
                order.getDiscountAmount(),
                order.getStatus(),
                order.getSourceType(),
                order.getExpireTime(),
                truncate(order.getRemark(), 200),
                maskName(order.getContactName()),
                maskPhone(order.getContactPhone()),
                maskAddress(order.getDeliveryAddress()),
                order.getRefundStatus(),
                order.getRefundOriginStatus(),
                order.getRefundMode(),
                truncate(order.getRefundReason(), 200),
                order.getRefundTime(),
                truncate(order.getRefundRejectReason(), 200),
                order.getReadyTime(),
                order.getCompletedTime(),
                order.getAfterSalesDeadline(),
                order.isCanCancel(),
                order.isCanApplyRefund(),
                order.isCanConfirmReceived(),
                order.isCanEscalate(),
                order.isCanReview(),
                order.getCreateTime(),
                safeItems, FulfillmentSummaryVO.from(order)
        );
    }

    private static String maskName(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.substring(0, 1) + "**";
    }

    private static String maskPhone(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        if (value.length() >= 7) {
            return value.substring(0, 3) + "****" + value.substring(value.length() - 4);
        }
        return value.substring(0, Math.min(2, value.length())) + "***";
    }

    private static String maskAddress(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        int visibleLength = value.length() <= 6 ? Math.min(2, value.length()) : 6;
        return value.substring(0, visibleLength) + "***";
    }

    private static String truncate(String value, int maxLength) {
        if (value == null || value.length() <= maxLength) {
            return value;
        }
        return value.substring(0, maxLength);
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
        private static Item from(OrderItemVO item) {
            String specs = item.getSkuName() != null && !item.getSkuName().isBlank()
                    ? item.getSkuName()
                    : item.getDishTags();
            return new Item(
                    item.getDishId(),
                    item.getSkuId(),
                    item.getDishName(),
                    item.getSkuName(),
                    item.getPrice(),
                    item.getQuantity(),
                    item.getAmount(),
                    truncate(specs, 200)
            );
        }
    }
}
