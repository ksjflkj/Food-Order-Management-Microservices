package com.foodorder.order.vo;

import java.math.BigDecimal;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class OrderCreateVO {
    private Long orderId;
    private String orderNo;
    private BigDecimal totalAmount;

}
