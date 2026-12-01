package com.foodorder.order.vo;

import lombok.Getter;
import lombok.Setter;
import java.math.BigDecimal;
import java.util.List;

@Getter
@Setter
public class AfterSalePreviewVO {
    private Long orderId;
    private Long version;
    private Long fulfillmentVersion;
    private BigDecimal goodsRefund;
    private BigDecimal packagingRefund;
    private BigDecimal deliveryRefund;
    private BigDecimal userRefund;
    private BigDecimal platformSubsidyWithdrawal;
    private BigDecimal merchantAdjustment;
    private String previewDigest;
    private String resourceStage;
    private Boolean restoreStock;
    private List<AfterSaleItemVO> items;
}
