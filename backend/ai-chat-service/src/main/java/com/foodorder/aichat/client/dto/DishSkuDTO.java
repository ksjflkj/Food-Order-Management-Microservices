package com.foodorder.aichat.client.dto;

import java.math.BigDecimal;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class DishSkuDTO {
    private Long skuId;
    private String skuKey;
    private String skuName;
    private BigDecimal price;
    private BigDecimal originalPrice;
    private Integer status;

}
