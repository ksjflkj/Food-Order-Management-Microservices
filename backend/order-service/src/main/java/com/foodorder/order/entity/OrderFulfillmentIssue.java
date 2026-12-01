package com.foodorder.order.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;
@Getter @Setter @TableName("order_fulfillment_issue")
public class OrderFulfillmentIssue {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long orderId;
    private String reporterType;
    private Long reporterId;
    private String reason;
    private String status;
    private String responsibleType;
    private Long responsibleId;
    private String resolution;
    private Long resolvedBy;
    private LocalDateTime resolvedTime;
    private LocalDateTime createTime;
}
