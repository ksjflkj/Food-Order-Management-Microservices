package com.foodorder.marketing.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

@TableName("point_exchange_item")
@Getter
@Setter
public class PointExchangeItem {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String name;
    private String type;
    private Long couponId;
    private String productName;
    private String productImage;
    private String productDescription;
    private Integer pointsCost;
    private Integer stock;
    private Integer totalStock;
    private Integer eachLimit;
    private String status;
    private LocalDateTime startTime;
    private LocalDateTime endTime;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;

}
