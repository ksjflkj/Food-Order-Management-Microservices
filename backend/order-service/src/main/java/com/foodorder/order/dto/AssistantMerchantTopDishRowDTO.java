package com.foodorder.order.dto;

import java.math.BigDecimal;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class AssistantMerchantTopDishRowDTO {
    private Long dishId;
    private String dishName;
    private Long salesCount = 0L;
    private BigDecimal salesAmount = BigDecimal.ZERO;

}
