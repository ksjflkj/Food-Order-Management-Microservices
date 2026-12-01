package com.foodorder.payment.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

@TableName("payment_refund")
@Getter
@Setter
public class PaymentRefund {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String refundNo;
    private String payNo;
    private Long orderId;
    private Long userId;
    private BigDecimal amount;
    private String channel;
    private String status;
    private String requestNo;
    private String thirdRefundNo;
    private String reason;
    private LocalDateTime refundedTime;
    private String notifyStatus;
    private Integer retryCount;
    private LocalDateTime nextRetryTime;
    private String lastError;
    private String claimToken;
    private LocalDateTime claimUntil;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;

}
