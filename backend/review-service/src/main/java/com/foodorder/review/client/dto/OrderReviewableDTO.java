package com.foodorder.review.client.dto;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class OrderReviewableDTO {
    private Long orderId;
    private String orderNo;
    private Long userId;
    private Long merchantId;
    private String merchantName;
    private String status;
    private Boolean reviewable;
    private String message;

}
