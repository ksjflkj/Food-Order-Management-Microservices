package com.foodorder.aichat.client.dto;

import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class ActivityDTO {
    private Long id;
    private String name;
    private String description;
    private String rules;
    private LocalDateTime startTime;
    private LocalDateTime endTime;
    private Long merchantId;
    private String merchantName;
    private String status;

}
