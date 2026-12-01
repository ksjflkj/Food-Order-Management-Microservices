package com.foodorder.payment.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

@TableName("payment_refund_protocol")
@Getter
@Setter
public class PaymentRefundProtocol {
    @TableId(type = IdType.INPUT) private Long refundId;
    private Long budgetId;
    private String afterSaleNo;
    private String requestNo;
    private String requestDigest;
    private Long amountCents;
    private String status;
    private String notifyStatus;
    private String claimToken;
    private LocalDateTime claimUntil;
    private LocalDateTime nextRetryTime;
    private Integer retryCount;
    private String lastError;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
