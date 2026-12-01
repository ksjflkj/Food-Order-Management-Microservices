package com.foodorder.order.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

@TableName("order_after_sale_item_balance")
@Getter
@Setter
public class OrderAfterSaleItemBalance {
    @TableId(type = IdType.INPUT) private Long orderItemId;
    private Long orderId;
    private Integer refundedQuantity;
    private LocalDateTime updateTime;
}
