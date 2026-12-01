package com.foodorder.order.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

@Getter @Setter @TableName("order_fulfillment_agreement")
public class OrderFulfillmentAgreement {
    @TableId(type = IdType.INPUT) private Long orderId;
    private Integer agreementVersion;
    private Long merchantId;
    private Long userId;
    private String fulfillmentMode;
    private String ruleVersion;
    private String sourceZone;
    private Long maxReadySeconds;
    private Long maxDeliverySeconds;
    private LocalDateTime enrolledAtUtc;
}
