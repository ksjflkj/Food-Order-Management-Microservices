package com.foodorder.payment.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

@TableName("payment_refund_budget")
@Getter
@Setter
public class PaymentRefundBudget {
    @TableId(type = IdType.AUTO) private Long id;
    private Long orderId;
    private String payNo;
    private Integer payAttempt;
    private Long userId;
    private Long paidCents;
    private Long refundedCents;
    private Long reservedCents;
    private String originalPayRequestNo;
    private String originalBizNo;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
