package com.foodorder.order.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class AssistantMerchantDailySalesRowDTO {
    private LocalDate salesDate;
    private Long paidOrderCount = 0L;
    private BigDecimal grossSalesAmount = BigDecimal.ZERO;
    private BigDecimal refundAmount = BigDecimal.ZERO;

}
