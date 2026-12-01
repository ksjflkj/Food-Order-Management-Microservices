package com.foodorder.aichat.client.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class AdminOrderDTO {
    private Long id;
    private String orderNo;
    private String username;
    private String shopName;
    private BigDecimal totalAmount;
    private String status;
    private String refundStatus;
    private boolean canArbitrate;
    private LocalDateTime createTime;

}
