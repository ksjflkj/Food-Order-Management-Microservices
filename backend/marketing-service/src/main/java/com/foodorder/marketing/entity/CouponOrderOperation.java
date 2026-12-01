package com.foodorder.marketing.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Getter
@Setter
@TableName("coupon_order_operation")
public class CouponOrderOperation {
    @TableId(type = IdType.INPUT)
    private Long orderId;
    private Long userId;
    private String status;
    private Long couponId;
    private Long couponUserId;
    private Long merchantId;
    private BigDecimal orderAmount;
    private BigDecimal discountAmount;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
