package com.foodorder.order.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;

@Getter
@Setter
@TableName("order_item_allocation")
public class OrderItemAllocation {
    @TableId(type = IdType.INPUT)
    private Long orderItemId;
    private Long orderId;
    private Integer itemNo;
    private Long priceVersion;
    private BigDecimal grossAmount;
    private BigDecimal merchantDiscount;
    private BigDecimal platformDiscount;
    private BigDecimal packagingFee;
    private BigDecimal payableAmount;
    private String unitsJson;
}
