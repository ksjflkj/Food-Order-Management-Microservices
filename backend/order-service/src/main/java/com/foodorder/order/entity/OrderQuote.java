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
@TableName("order_quote")
public class OrderQuote {
    @TableId(type = IdType.INPUT)
    private String quoteNo;
    private Long userId;
    private Long merchantId;
    private String merchantName;
    private String fulfillmentMode;
    private Long addressId;
    private Long couponId;
    private Long ruleVersion;
    private Integer pricingVersion;
    private String cartDigest;
    private String productDigest;
    private String businessDigest;
    private String promotionDigest;
    private BigDecimal goodsAmount;
    private BigDecimal merchantDiscount;
    private BigDecimal platformDiscount;
    private BigDecimal packagingFee;
    private BigDecimal deliveryFee;
    private BigDecimal totalAmount;
    private String snapshotJson;
    private LocalDateTime expiresAt;
    private LocalDateTime createTime;
}
