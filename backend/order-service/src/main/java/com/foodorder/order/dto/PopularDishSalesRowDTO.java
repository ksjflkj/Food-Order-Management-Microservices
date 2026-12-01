package com.foodorder.order.dto;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class PopularDishSalesRowDTO {
    private Long merchantId;
    private Long dishId;
    private Long salesQuantity;
}
