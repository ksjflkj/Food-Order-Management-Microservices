package com.foodorder.order.client.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class PaymentPayRequestDTO {
    private Long orderId;
    private String channel;
    private String requestNo;
    private String orderNo;
    private BigDecimal amount;
    private String orderStatus;
    private LocalDateTime expireTime;

}
