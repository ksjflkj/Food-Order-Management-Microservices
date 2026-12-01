package com.foodorder.product.vo;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class InternalDishSnapshotVO {
    private Long id;
    private Long merchantId;
    private String name;
    private String image;
    private BigDecimal price;
    private BigDecimal packagingFee;
    private Long priceVersion;
    private Integer status;
    private Integer stock;
    private List<InternalDishSkuSnapshotVO> skus = new ArrayList<>();

}
