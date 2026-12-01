package com.foodorder.product.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

@TableName("seckill_stock_release")
@Getter
@Setter
public class SeckillStockRelease {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long reservationId;
    private String releaseNo;
    private String releaseType;
    private Integer quantity;
    private LocalDateTime createTime;

}