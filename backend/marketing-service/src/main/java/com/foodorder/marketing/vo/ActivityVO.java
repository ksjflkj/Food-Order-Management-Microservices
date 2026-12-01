package com.foodorder.marketing.vo;

import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class ActivityVO {
    private Long id;
    private String name;
    private String description;
    private String rules;
    private LocalDateTime startTime;
    private LocalDateTime endTime;
    private Long merchantId;
    private String merchantName;
    private String status;
    private String runtimeStatus;

}
