package com.foodorder.order.vo;

import lombok.Getter;
import lombok.Setter;
import java.time.LocalDateTime;

@Getter @Setter
public class FulfillmentIssueVO {
    private Long id;
    private String reporterType;
    private String reason;
    private String status;
    private String responsibleType;
    private Long responsibleId;
    private String resolution;
    private LocalDateTime createTime;
    private LocalDateTime resolvedTime;
}
