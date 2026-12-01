package com.foodorder.product.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

@TableName("seckill_stock_reservation")
@Getter
@Setter
public class SeckillStockReservation {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String reservationNo;
    private Long activityId;
    private Long dishId;
    private Integer reservedQuantity;
    private Integer consumedQuantity;
    private Integer releasedQuantity;
    private Boolean unlimitedStock;
    private String status;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;

}