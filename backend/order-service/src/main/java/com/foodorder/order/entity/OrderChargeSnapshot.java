package com.foodorder.order.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Getter
@Setter
@TableName("order_charge_snapshot")
public class OrderChargeSnapshot {
    @TableId(type = IdType.INPUT)
    private Long orderId;
    private String quoteNo;
    private Integer pricingVersion;
    private Long ruleVersion;
    private BigDecimal goodsAmount;
    private BigDecimal merchantDiscount;
    private BigDecimal platformDiscount;
    private BigDecimal packagingFee;
    private BigDecimal deliveryFee;
    private BigDecimal totalAmount;
    private String cartDigest;
    private String productDigest;
    private String businessDigest;
    private String promotionDigest;
    private String snapshotJson;
    private LocalDateTime createTime;
}
