package com.foodorder.seckill.client.dto;

import java.math.BigDecimal;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class ProductDishSnapshotDTO {
    private Long id;
    private Long merchantId;
    private String name;
    private String image;
    private BigDecimal price;
    private Integer status;
    private Integer stock;

}
