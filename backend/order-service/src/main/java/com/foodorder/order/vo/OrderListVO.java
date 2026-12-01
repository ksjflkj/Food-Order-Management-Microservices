package com.foodorder.order.vo;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class OrderListVO extends OrderLifecycleVO {
    private Long id;
    private String orderNo;
    private Long merchantId;
    private String merchantName;
    private BigDecimal totalAmount;
    private String status;
    private String sourceType;
    private LocalDateTime expireTime;
    private String contactName;
    private String deliveryAddress;
    private LocalDateTime createTime;

}
