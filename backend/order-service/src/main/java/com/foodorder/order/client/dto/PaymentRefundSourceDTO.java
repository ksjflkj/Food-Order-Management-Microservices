package com.foodorder.order.client.dto;

import lombok.Getter;
import lombok.Setter;
import java.math.BigDecimal;

@Getter
@Setter
public class PaymentRefundSourceDTO {
    private Long orderId;
    private String payNo;
    private Integer payAttempt;
    private BigDecimal amount;
    private String status;
}
