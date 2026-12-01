package com.foodorder.product.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

@TableName("dish_sku")
@Getter
@Setter
public class DishSku {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long dishId;
    private String skuKey;
    private String skuName;
    private BigDecimal price;
    /** 空值继承菜品包装费；零值是显式免收。 */
    private BigDecimal packagingFee;
    private BigDecimal originalPrice;
    private Integer status;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;

}
