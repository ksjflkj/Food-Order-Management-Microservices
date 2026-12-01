package com.foodorder.order.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

@Getter @Setter @TableName("order_fulfillment_promise")
public class OrderFulfillmentPromise {
    @TableId(type = IdType.INPUT) private Long orderId;
    private String requestNo;
    private String source;
    private Long acceptedBy;
    private LocalDateTime acceptedAtUtc;
    private LocalDateTime promisedReadyAtUtc;
    private LocalDateTime promisedDeliveryAtUtc;
}
