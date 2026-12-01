package com.foodorder.order.client.dto;

import java.math.BigDecimal;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class PaymentRefundResultDTO {
    private String refundNo;
    private String payNo;
    private Long orderId;
    private BigDecimal amount;
    private String status;

}
