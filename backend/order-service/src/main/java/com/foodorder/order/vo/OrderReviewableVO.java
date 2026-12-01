package com.foodorder.order.vo;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class OrderReviewableVO {
    private Long orderId;
    private String orderNo;
    private Long userId;
    private Long merchantId;
    private String merchantName;
    private String status;
    private Boolean reviewable;
    private String message;

}
