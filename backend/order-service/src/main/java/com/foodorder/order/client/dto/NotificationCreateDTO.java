package com.foodorder.order.client.dto;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class NotificationCreateDTO {
    private String receiverType;
    private Long receiverId;
    private String category;
    private String title;
    private String content;
    private String bizType;
    private Long bizId;
    private String level;
    private String requestNo;

}
