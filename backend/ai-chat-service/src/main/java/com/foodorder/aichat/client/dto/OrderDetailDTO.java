package com.foodorder.aichat.client.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class OrderDetailDTO {
    private String orderNo;
    private String merchantName;
    private BigDecimal totalAmount;
    private String status;
    private String remark;
    private String contactName;
    private String contactPhone;
    private String deliveryAddress;
    private LocalDateTime createTime;

}
