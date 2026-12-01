package com.foodorder.order.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;
@Getter @Setter @TableName("order_fulfillment_action")
public class OrderFulfillmentAction {
    private String requestKeyVersion;
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long orderId;
    private String requestNo;
    private String action;
    private String actorType;
    private Long actorId;
    private String requestDigest;
    private Long resultingVersion;
    private String resultStatus;
    private String resultMessage;
    private LocalDateTime createTime;
}
