package com.foodorder.payment.vo;

import java.math.BigDecimal;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class PaymentRefundVO {
    private Long id;
    private String refundNo;
    private String payNo;
    private Long orderId;
    private BigDecimal amount;
    private String channel;
    private String status;

}
