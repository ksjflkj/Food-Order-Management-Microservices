package com.foodorder.order.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.TableField;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

@TableName("orders")
@Getter
@Setter
public class Order {
    // 履约事实独立保存；旧行不补造阶段，避免改变旧订单的映射和事实。
    @TableField(exist = false) private Integer fulfillmentVersion;
    @TableField(exist = false) private Long fulfillmentRowVersion;
    @TableField(exist = false) private String preparationStatus;
    @TableField(exist = false) private String deliveryStatus;
    @TableField(exist = false) private LocalDateTime estimatedReadyTime;
    @TableField(exist = false) private LocalDateTime preparationStartedTime;
    @TableField(exist = false) private LocalDateTime dispatchedTime;
    @TableField(exist = false) private LocalDateTime deliveredTime;
    @TableField(exist = false) private LocalDateTime pickedUpTime;
    @TableField(exist = false) private Integer openIssueCount;
    @TableId(type = IdType.AUTO)
    private Long id;
    private String orderNo;
    private String sourceType;
    private String sourceNo;
    private String requestFingerprint;
    private Long sourceActivityId;
    private Long userId;
    private Long merchantId;
    private String merchantName;
    private BigDecimal totalAmount;
    private BigDecimal originalAmount;
    private BigDecimal discountAmount;
    /**
     * 定价是否定格。普通下单两阶段流程：事务1写 false（金额未含折扣），折扣回写的事务2置 true。
     * 支付快照对 PENDING_PAYMENT 且显式 false 的订单拒发（getPaymentSnapshot 的定价闸门）。
     * null 视为已定格：秒杀物化路径与存量行走列默认值 1。
     */
    private Boolean pricingFinalized;
    private Integer pricingVersion;
    private String fulfillmentMode;
    private String quoteNo;
    private String status;
    private String refundStatus;
    private String refundOriginStatus;
    private String remark;
    private String contactName;
    private String contactPhone;
    private String deliveryAddress;
    private Long addressId;
    private LocalDateTime expireTime;
    private LocalDateTime readyTime;
    private LocalDateTime receivedTime;
    private LocalDateTime completedTime;
    private String refundReason;
    private String refundRequestNo;
    private LocalDateTime refundTime;
    private String refundRejectReason;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;

}
