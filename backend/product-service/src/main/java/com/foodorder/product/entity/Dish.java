package com.foodorder.product.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

@TableName("dish")
@Getter
@Setter
public class Dish {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long merchantId;
    private Long categoryId;
    private String name;
    private String image;
    private BigDecimal price;
    private BigDecimal packagingFee;
    private Long priceVersion;
    private BigDecimal originalPrice;
    private String description;
    private Integer status;
    private Integer sales;
    private Integer stock;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;

}
