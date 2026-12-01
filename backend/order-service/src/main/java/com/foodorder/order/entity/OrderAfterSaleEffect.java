package com.foodorder.order.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

@TableName("order_after_sale_effect")
@Getter
@Setter
public class OrderAfterSaleEffect {
    @TableId(type = IdType.AUTO) private Long id;
    private Long orderId;
    private Long afterSaleId;
    private String effectKind;
    private String requestNo;
    private String payloadJson;
    private String status;
    private String claimToken;
    private LocalDateTime claimUntil;
    private Integer retryCount;
    private LocalDateTime nextRetryTime;
    private String lastError;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
