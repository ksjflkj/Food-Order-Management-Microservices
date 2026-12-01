package com.foodorder.payment.client.dto;

import lombok.Getter;
import lombok.Setter;
import java.math.BigDecimal;

@Getter
@Setter
public class AfterSaleRefundCallbackDTO {
    private String afterSaleNo;
    private String refundNo;
    private String requestNo;
    private String payNo;
    private Integer payAttempt;
    private BigDecimal amount;
}
