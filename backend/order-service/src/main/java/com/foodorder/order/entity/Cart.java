package com.foodorder.order.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

@TableName("cart")
@Getter
@Setter
public class Cart {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long userId;
    private Long merchantId;
    private Long dishId;
    private Long skuId;
    private Integer quantity;
    private String dishTags;
    private String specKey;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;

}
