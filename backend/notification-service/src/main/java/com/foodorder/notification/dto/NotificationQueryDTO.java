package com.foodorder.notification.dto;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class NotificationQueryDTO {
    private Long current = 1L;
    private Long size = 10L;
    private String status;
    private String category;

}
