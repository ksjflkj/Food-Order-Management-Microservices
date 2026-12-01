package com.foodorder.order.client.dto;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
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
    private BigDecimal packagingFee;
    private Long priceVersion;
    private Integer status;
    private Integer stock;
    private List<ProductDishSkuSnapshotDTO> skus = new ArrayList<>();

}
