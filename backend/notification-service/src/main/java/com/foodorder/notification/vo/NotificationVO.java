package com.foodorder.notification.vo;

import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class NotificationVO {
    private Long id;
    private String receiverType;
    private Long receiverId;
    private String category;
    private String title;
    private String content;
    private String bizType;
    private Long bizId;
    private String level;
    private String status;
    private LocalDateTime readTime;
    private LocalDateTime createTime;

}
