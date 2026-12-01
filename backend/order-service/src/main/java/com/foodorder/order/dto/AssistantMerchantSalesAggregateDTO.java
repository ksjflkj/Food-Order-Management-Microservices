package com.foodorder.order.dto;

import java.math.BigDecimal;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class AssistantMerchantSalesAggregateDTO {
    private Long orderCount = 0L;
    private Long paidOrderCount = 0L;
    private Long completedOrderCount = 0L;
    private Long refundOrderCount = 0L;
    private BigDecimal grossSalesAmount = BigDecimal.ZERO;
    private BigDecimal refundAmount = BigDecimal.ZERO;

}
