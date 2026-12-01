package com.foodorder.order.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

@Getter @Setter @TableName("order_fulfillment_estimate_change")
public class OrderFulfillmentEstimateChange {
    @TableId(type = IdType.AUTO) private Long id;
    private Long orderId;
    private String requestNo;
    private Long estimateVersion;
    private String actorType;
    private Long actorId;
    private String reason;
    private LocalDateTime previousReadyAtUtc;
    private LocalDateTime previousDeliveryAtUtc;
    private LocalDateTime readyAtUtc;
    private LocalDateTime deliveryAtUtc;
    private LocalDateTime createdAtUtc;
}
