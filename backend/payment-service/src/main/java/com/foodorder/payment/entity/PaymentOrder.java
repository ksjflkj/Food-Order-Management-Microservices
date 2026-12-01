package com.foodorder.payment.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

@TableName("payment_order")
@Getter
@Setter
public class PaymentOrder {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String payNo;
    private Long orderId;
    private Long userId;
    private BigDecimal amount;
    private String channel;
    private String status;
    /**
     * 支付尝试序号，从 1 递增。CLOSED 支付单重开时 +1，
     * 用于隔离钱包幂等键（WALLET_PAY_ORDER_{orderId}_ATTEMPT_{n}）——
     * 若重开后复用同一幂等键，钱包会把新请求当作上一轮已完成的请求返回旧流水，
     * 导致「没有真扣钱却把支付单标成 PAID」。
     */
    private Integer payAttempt;
    private String requestNo;
    private String thirdTradeNo;
    private LocalDateTime paidTime;
    private String notifyStatus;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;

}
