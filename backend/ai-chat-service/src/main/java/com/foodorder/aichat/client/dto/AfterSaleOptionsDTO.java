package com.foodorder.aichat.client.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.foodorder.common.constant.RefundReasonCode;
import java.math.BigDecimal;
import java.util.List;

@JsonIgnoreProperties(ignoreUnknown=true)
public record AfterSaleOptionsDTO(boolean enabled,boolean canApply,String eligibilityMessage,Long version,Long fulfillmentVersion,
        Long activeAfterSaleId,BigDecimal refundedAmount,BigDecimal packagingRemaining,BigDecimal deliveryRemaining,List<RefundReasonCode> allowedReasons,List<Item> items) {
    public record Item(Long orderItemId,String dishName,int originalQuantity,int refundedQuantity,int remainingQuantity) {}
}
