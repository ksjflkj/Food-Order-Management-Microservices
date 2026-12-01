package com.foodorder.order.client.dto;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class PaymentRefundRequestDTO {
    private Long orderId;
    private String requestNo;
    private String reason;

}
