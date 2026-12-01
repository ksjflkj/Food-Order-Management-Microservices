package com.foodorder.order.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;
@Getter @Setter @TableName("order_fulfillment")
public class OrderFulfillment {
    @TableId(type = IdType.INPUT)
    private Long orderId;
    private Integer fulfillmentVersion;
    private Long rowVersion;
    private String fulfillmentMode;
    private String preparationStatus;
    private String deliveryStatus;
    private LocalDateTime estimatedReadyTime;
    private LocalDateTime preparationStartedTime;
    private LocalDateTime dispatchedTime;
    private LocalDateTime deliveredTime;
    private LocalDateTime pickedUpTime;
    private Integer openIssueCount;
    private LocalDateTime pickupRemindedTime;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
