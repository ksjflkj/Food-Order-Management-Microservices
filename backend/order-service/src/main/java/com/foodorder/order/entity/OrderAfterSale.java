package com.foodorder.order.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@TableName("order_after_sale")
@Getter
@Setter
public class OrderAfterSale {
    @TableId(type = IdType.AUTO) private Long id;
    private String afterSaleNo;
    private Long orderId;
    private Long userId;
    private Long merchantId;
    private Long rowVersion;
    private String status;
    private String requestNo;
    private String requestDigest;
    private String reasonCode;
    private String reasonDetails;
    private String decisionReason;
    private String evidenceFileIdsJson;
    private BigDecimal goodsRefund;
    private BigDecimal packagingRefund;
    private BigDecimal deliveryRefund;
    private BigDecimal userRefund;
    private BigDecimal platformSubsidyWithdrawal;
    private BigDecimal merchantAdjustment;
    private String resourceStage;
    private Boolean restoreStock;
    private Boolean resourceCompleted;
    private Long originalFulfillmentVersion;
    private String payNo;
    private Integer payAttempt;
    private String paymentRequestNo;
    private String refundNo;
    private LocalDateTime approvedTime;
    private LocalDateTime refundedTime;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
