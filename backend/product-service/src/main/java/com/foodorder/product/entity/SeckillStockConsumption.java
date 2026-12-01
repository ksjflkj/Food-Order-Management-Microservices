package com.foodorder.product.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

@TableName("seckill_stock_consumption")
@Getter
@Setter
public class SeckillStockConsumption {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long reservationId;
    private String seckillNo;
    private Long orderId;
    private Integer quantity;
    private String status;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;

}