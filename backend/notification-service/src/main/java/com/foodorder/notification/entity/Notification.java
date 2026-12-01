package com.foodorder.notification.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

@TableName("notification")
@Getter
@Setter
public class Notification {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String receiverType;
    private Long receiverId;
    private String category;
    private String title;
    private String content;
    private String bizType;
    private Long bizId;
    /**
     * 通知幂等键，对应 uk_notification_dedupe_key。
     * 订单侧通知走 outbox（at-least-once），同一业务事件会被重投多次，
     * 没有该唯一键则每次重投都插出一条新通知。
     */
    private String dedupeKey;
    private String level;
    private String status;
    private LocalDateTime readTime;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;

}
