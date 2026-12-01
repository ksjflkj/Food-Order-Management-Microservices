package com.foodorder.order.vo;

import java.math.BigDecimal;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class CartVO {
    private Long id;
    private Long dishId;
    private Long skuId;
    private Long merchantId;
    private String dishName;
    private String dishImage;
    private BigDecimal price;
    private Integer quantity;
    private Integer stock;
    private String shopName;
    private String dishTags;

}
