package com.foodorder.order.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

@Getter @Setter @TableName("order_fulfillment_estimate")
public class OrderFulfillmentEstimate {
    @TableId(type = IdType.INPUT) private Long orderId;
    private Long estimateVersion;
    private LocalDateTime readyAtUtc;
    private LocalDateTime deliveryAtUtc;
    private LocalDateTime updatedAtUtc;
}
