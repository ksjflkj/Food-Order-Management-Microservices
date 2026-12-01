package com.foodorder.order.client.dto;

import lombok.Getter;
import lombok.Setter;
import java.math.BigDecimal;

@Getter
@Setter
public class PaymentPartialRefundRequestDTO {
    private Long orderId;
    private String payNo;
    private Integer payAttempt;
    private String afterSaleNo;
    private String requestNo;
    private BigDecimal amount;
    private String reason;
}
