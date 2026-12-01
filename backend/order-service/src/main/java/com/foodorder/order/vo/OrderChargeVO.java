package com.foodorder.order.vo;

import java.math.BigDecimal;

/** 只公开冻结的费用，不把地址、营销资格和规则内部事实发送给三端。 */
public record OrderChargeVO(Integer pricingVersion, Long ruleVersion, BigDecimal goodsAmount,
                            BigDecimal merchantDiscount, BigDecimal platformDiscount,
                            BigDecimal packagingFee, BigDecimal deliveryFee, BigDecimal totalAmount) { }
