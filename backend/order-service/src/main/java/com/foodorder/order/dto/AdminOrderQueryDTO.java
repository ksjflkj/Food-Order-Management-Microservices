package com.foodorder.order.dto;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class AdminOrderQueryDTO {
    private String orderNo;
    private String status;
    private String refundStatus;
    private Long current = 1L;
    private Long size = 10L;

}
