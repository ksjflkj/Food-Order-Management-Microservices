package com.foodorder.product.vo;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class MerchantDishVO {
    private Long id;
    private Long merchantId;
    private Long categoryId;
    private String categoryName;
    private String name;
    private String image;
    private BigDecimal price;
    private BigDecimal packagingFee;
    private Long priceVersion;
    private BigDecimal originalPrice;
    private String description;
    private Integer status;
    private Integer sales;
    private Integer stock;
    private List<DishSpecGroupVO> specGroups = new ArrayList<>();
    private List<DishSkuVO> skus = new ArrayList<>();

}
