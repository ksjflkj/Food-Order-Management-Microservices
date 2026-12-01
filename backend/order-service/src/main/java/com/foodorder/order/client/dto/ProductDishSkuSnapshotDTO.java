package com.foodorder.order.client.dto;

import java.math.BigDecimal;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class ProductDishSkuSnapshotDTO {
    private Long skuId;
    private String skuKey;
    private String skuName;
    private BigDecimal price;
    private BigDecimal packagingFee;
    private BigDecimal originalPrice;
    private Integer status;

}
