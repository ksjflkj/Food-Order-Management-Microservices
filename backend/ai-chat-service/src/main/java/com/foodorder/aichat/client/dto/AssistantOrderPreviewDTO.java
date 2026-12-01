package com.foodorder.aichat.client.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record AssistantOrderPreviewDTO(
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
        Charges charges,
        Boolean canCreate,
        String reason
) {
    public AssistantOrderPreviewDTO(String previewVersion, Instant expiresAt, Long merchantId, String merchantName,
                                 BigDecimal originalAmount, BigDecimal activityDiscount, BigDecimal couponDiscount,
                                 BigDecimal discountAmount, BigDecimal payableAmount, Long addressId,
                                 String maskedContactName, String maskedContactPhone, String deliveryAreaSummary,
                                 Long couponId, String remark, List<Item> items) {
        this(previewVersion, expiresAt, merchantId, merchantName, originalAmount, activityDiscount, couponDiscount,
                discountAmount, payableAmount, addressId, maskedContactName, maskedContactPhone, deliveryAreaSummary,
                couponId, remark, items, null, null, null, null, null);
    }

    public AssistantOrderPreviewDTO {
        items = items == null ? List.of() : List.copyOf(items);
    }

    public record Charges(Integer pricingVersion, Long ruleVersion, BigDecimal goodsAmount,
                          BigDecimal merchantDiscount, BigDecimal platformDiscount,
                          BigDecimal packagingFee, BigDecimal deliveryFee, BigDecimal totalAmount) { }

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
