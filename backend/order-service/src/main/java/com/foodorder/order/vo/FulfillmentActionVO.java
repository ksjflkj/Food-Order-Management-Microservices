package com.foodorder.order.vo;

import lombok.Getter;
import lombok.Setter;
import java.time.LocalDateTime;
@Getter @Setter
public class FulfillmentActionVO {
    private Long orderId;
    private String requestNo;
    private String action;
    private String actorType;
    private Long resultingVersion;
    private String resultStatus;
    private String resultMessage;
    private LocalDateTime createTime;
}
