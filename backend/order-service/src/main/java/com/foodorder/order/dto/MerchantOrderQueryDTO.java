package com.foodorder.order.dto;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class MerchantOrderQueryDTO {
    private String status;
    private String refundStatus;
    private String keyword;
    private Long current = 1L;
    private Long size = 10L;

}
