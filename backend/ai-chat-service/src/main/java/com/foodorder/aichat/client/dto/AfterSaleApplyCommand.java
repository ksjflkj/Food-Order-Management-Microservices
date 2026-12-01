package com.foodorder.aichat.client.dto;

import com.foodorder.common.constant.RefundReasonCode;
import java.math.BigDecimal;
import java.util.List;

public record AfterSaleApplyCommand(String requestNo,Long expectedVersion,Long expectedFulfillmentVersion,List<ItemQuantity> items,
        BigDecimal packagingRefund,BigDecimal deliveryRefund,RefundReasonCode reasonCode,String reasonDetails,List<Long> evidenceFileIds,String previewDigest) {
    public AfterSaleApplyCommand { items=List.copyOf(items); evidenceFileIds=List.copyOf(evidenceFileIds); }
    public record ItemQuantity(Long orderItemId,int quantity) {}
}
