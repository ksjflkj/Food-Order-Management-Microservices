package com.foodorder.aichat.client.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.math.BigDecimal;
import java.util.List;

@JsonIgnoreProperties(ignoreUnknown=true)
public record AfterSalePreviewDTO(Long orderId,Long version,Long fulfillmentVersion,BigDecimal goodsRefund,BigDecimal packagingRefund,
        BigDecimal deliveryRefund,BigDecimal userRefund,String previewDigest,String resourceStage,Boolean restoreStock,List<Item> items) {
    @JsonIgnoreProperties(ignoreUnknown=true)
    public record Item(Long orderItemId,Integer firstUnitNo,Integer quantity,BigDecimal goodsRefund) {}
}
