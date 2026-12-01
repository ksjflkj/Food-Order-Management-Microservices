package com.foodorder.order.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

@TableName("order_event_outbox")
@Getter
@Setter
public class OrderEventOutbox {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String eventId;
    private Long orderId;
    private String orderNo;
    private Long userId;
    private Long merchantId;
    private String eventType;
    private String payload;
    private String status;
    private Integer retryCount;
    private LocalDateTime nextRetryTime;
    private String lastError;
    private LocalDateTime processedTime;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;

}
