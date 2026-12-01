package com.foodorder.order.vo;

import lombok.Getter;
import lombok.Setter;
import java.math.BigDecimal;
import java.util.List;

@Getter
@Setter
public class AfterSaleOverviewVO {
    private boolean enabled;
    private boolean canApply;
    private boolean evidenceUploadEnabled;
    private List<com.foodorder.common.constant.RefundReasonCode> allowedReasons;
    private String eligibilityMessage;
    private Long version;
    private Long fulfillmentVersion;
    private Long activeAfterSaleId;
    private BigDecimal refundedAmount;
    private BigDecimal packagingRemaining;
    private BigDecimal deliveryRemaining;
    private List<Item> items;
    public record Item(Long orderItemId, String dishName, int originalQuantity, int refundedQuantity, int remainingQuantity) {}
}
