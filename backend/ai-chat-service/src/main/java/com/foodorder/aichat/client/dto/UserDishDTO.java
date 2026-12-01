package com.foodorder.aichat.client.dto;

import java.math.BigDecimal;
import java.util.List;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class UserDishDTO {
    private Long id;
    private Long merchantId;
    private Long categoryId;
    private String categoryName;
    private String name;
    private BigDecimal price;
    private BigDecimal originalPrice;
    private String description;
    private Integer sales;
    private Integer stock;
    private String image;
    private List<DishSpecGroupDTO> specGroups;
    private List<DishSkuDTO> skus;

}
