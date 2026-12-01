package com.foodorder.product.vo;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class UserDishListVO {
    private Long id;
    private Long merchantId;
    private Long categoryId;
    private String categoryName;
    private String name;
    private String image;
    private BigDecimal price;
    private BigDecimal originalPrice;
    private String description;
    private Integer sales;
    private Integer stock;
    private List<DishSpecGroupVO> specGroups = new ArrayList<>();
    private List<DishSkuVO> skus = new ArrayList<>();

    public UserDishListVO() {
    }

    public UserDishListVO(
            Long id,
            Long categoryId,
            String categoryName,
            String name,
            String image,
            BigDecimal price,
            BigDecimal originalPrice,
            String description,
            Integer sales,
            Integer stock
    ) {
        this.id = id;
        this.categoryId = categoryId;
        this.categoryName = categoryName;
        this.name = name;
        this.image = image;
        this.price = price;
        this.originalPrice = originalPrice;
        this.description = description;
        this.sales = sales;
        this.stock = stock;
    }

}
