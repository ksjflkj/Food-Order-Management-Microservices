package com.foodorder.seckill.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

@TableName("seckill_order")
@Getter
@Setter
public class SeckillOrder {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String seckillNo;
    private Long activityId;
    private LocalDateTime activityEndTime;
    private Long dishId;
    private Long merchantId;
    private Long userId;
    private Long addressId;
    private String contactName;
    private String contactPhone;
    private String deliveryAddress;
    private String remark;
    private String merchantNameSnapshot;
    private String dishNameSnapshot;
    private String dishImageSnapshot;
    private BigDecimal originalPriceSnapshot;
    private Integer quantity;
    private BigDecimal seckillPrice;
    private BigDecimal amount;
    private Long orderId;
    private String orderNo;
    private LocalDateTime expireTime;
    private String materializeStatus;
    private Integer materializeRetryCount;
    private LocalDateTime materializeNextRetryTime;
    private String materializeError;
    private String releaseStatus;
    private String releaseReason;
    private String releaseMode;
    private Integer releaseRetryCount;
    private LocalDateTime releaseNextRetryTime;
    private String releaseError;
    private String status;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;

}
