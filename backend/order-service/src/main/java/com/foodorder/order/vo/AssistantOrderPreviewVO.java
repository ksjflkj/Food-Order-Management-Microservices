package com.foodorder.order.vo;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record AssistantOrderPreviewVO(
        String previewVersion,
        Instant expiresAt,
        Long merchantId,
        String merchantName,
        BigDecimal originalAmount,
        BigDecimal activityDiscount,
        BigDecimal couponDiscount,
        BigDecimal discountAmount,
        BigDecimal payableAmount,
        Long addressId,
        String maskedContactName,
        String maskedContactPhone,
        String deliveryAreaSummary,
        Long couponId,
        String remark,
        List<Item> items,
        String quoteNo,
        String fulfillmentMode,
        OrderChargeVO charges,
        Boolean canCreate,
        String reason
) {
    public AssistantOrderPreviewVO(String previewVersion, Instant expiresAt, Long merchantId, String merchantName,
                                 BigDecimal originalAmount, BigDecimal activityDiscount, BigDecimal couponDiscount,
                                 BigDecimal discountAmount, BigDecimal payableAmount, Long addressId,
                                 String maskedContactName, String maskedContactPhone, String deliveryAreaSummary,
                                 Long couponId, String remark, List<Item> items) {
        this(previewVersion, expiresAt, merchantId, merchantName, originalAmount, activityDiscount, couponDiscount,
                discountAmount, payableAmount, addressId, maskedContactName, maskedContactPhone, deliveryAreaSummary,
                couponId, remark, items, null, null, null, null, null);
    }

    public AssistantOrderPreviewVO {
        items = items == null ? List.of() : List.copyOf(items);
    }

    public record Item(
            Long cartItemId,
            Long dishId,
            Long skuId,
            String dishName,
            String selectedSpecs,
            BigDecimal price,
            Integer quantity,
            BigDecimal amount
    ) {
    }
}
