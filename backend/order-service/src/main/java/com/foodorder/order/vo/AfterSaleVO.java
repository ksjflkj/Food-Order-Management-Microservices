package com.foodorder.order.vo;

import lombok.Getter;
import lombok.Setter;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

@Getter
@Setter
public class AfterSaleVO {
    private Long id;
    private String afterSaleNo;
    private Long orderId;
    private Long rowVersion;
    private String status;
    private String reasonCode;
    private String reasonDetails;
    private String decisionReason;
    private BigDecimal goodsRefund;
    private BigDecimal packagingRefund;
    private BigDecimal deliveryRefund;
    private BigDecimal userRefund;
    private BigDecimal platformSubsidyWithdrawal;
    private BigDecimal merchantAdjustment;
    private String resourceStage;
    private Boolean restoreStock;
    private Boolean resourceCompleted;
    private LocalDateTime approvedTime;
    private LocalDateTime refundedTime;
    private LocalDateTime createTime;
    private List<AfterSaleItemVO> items;
    private List<Long> evidenceFileIds;
    private AfterSaleHandlingVO handling;
    private List<String> allowedActions;
    private java.util.Map<String,String> unavailableReasons;
}
