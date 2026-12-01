package com.foodorder.order.client.dto;

import java.math.BigDecimal;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class PaymentPayResultDTO {
    private Long id;
    private String payNo;
    private Long orderId;
    private BigDecimal amount;
    private String channel;
    private String status;

}
