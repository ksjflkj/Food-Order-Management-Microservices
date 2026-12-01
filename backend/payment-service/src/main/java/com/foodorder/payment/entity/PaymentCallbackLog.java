package com.foodorder.payment.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

@TableName("payment_callback_log")
@Getter
@Setter
public class PaymentCallbackLog {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String payNo;
    private String channel;
    private String eventType;
    private String payload;
    private String processStatus;
    private String message;
    private LocalDateTime createTime;

}
