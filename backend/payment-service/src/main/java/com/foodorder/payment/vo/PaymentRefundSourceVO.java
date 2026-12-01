package com.foodorder.payment.vo;

import lombok.Getter;
import lombok.Setter;
import java.math.BigDecimal;

@Getter
@Setter
public class PaymentRefundSourceVO {
    private Long orderId;
    private String payNo;
    private Integer payAttempt;
    private BigDecimal amount;
    private String status;
}
