package com.foodorder.aichat.client.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class OrderListDTO {
    private String orderNo;
    private String merchantName;
    private BigDecimal totalAmount;
    private String status;
    private LocalDateTime createTime;

}
