package com.foodorder.order.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

@TableName("order_item")
@Getter
@Setter
public class OrderItem {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long orderId;
    private Long dishId;
    private Long skuId;
    private String dishName;
    private String dishImage;
    private String skuName;
    private BigDecimal price;
    private Integer quantity;
    private BigDecimal amount;
    private String dishTags;
    private String specKey;
    private LocalDateTime createTime;

}
