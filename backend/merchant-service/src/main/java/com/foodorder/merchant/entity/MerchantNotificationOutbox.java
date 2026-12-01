package com.foodorder.merchant.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

@TableName("merchant_notification_outbox")
@Getter
@Setter
public class MerchantNotificationOutbox {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String requestNo;
    private String receiverType;
    private Long receiverId;
    private String category;
    private String title;
    private String content;
    private String bizType;
    private Long bizId;
    private String level;
    private String status;
    private Integer retryCount;
    private LocalDateTime nextRetryTime;
    private String lastError;
    private LocalDateTime processedTime;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
