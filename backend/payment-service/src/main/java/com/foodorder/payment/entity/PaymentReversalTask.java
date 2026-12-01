package com.foodorder.payment.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

@TableName("payment_reversal_task")
@Getter
@Setter
public class PaymentReversalTask {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long orderId;
    private String payNo;
    private Long userId;
    private BigDecimal amount;
    private String channel;
    private Integer payAttempt;
    private String requestNo;
    private String reason;
    private String status;
    private Integer retryCount;
    private LocalDateTime nextRetryTime;
    private String lastError;
    private String claimToken;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;

}
