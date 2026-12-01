package com.foodorder.order.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;

@TableName("order_after_sale_item")
@Getter
@Setter
public class OrderAfterSaleItem {
    @TableId(type = IdType.AUTO) private Long id;
    private Long afterSaleId;
    private Long orderItemId;
    private Integer firstUnitNo;
    private Integer quantity;
    private BigDecimal goodsRefund;
    private BigDecimal platformSubsidyWithdrawal;
    private BigDecimal merchantDiscount;
}
