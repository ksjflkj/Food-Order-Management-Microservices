package com.foodorder.order.vo;

import java.math.BigDecimal;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class OrderItemVO {
    private Long id;
    private Long dishId;
    private Long skuId;
    private String dishName;
    private String dishImage;
    private String skuName;
    private BigDecimal price;
    private Integer quantity;
    private BigDecimal amount;
    private String dishTags;
    private String specKey;

}
