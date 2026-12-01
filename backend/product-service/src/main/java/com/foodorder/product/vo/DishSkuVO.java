package com.foodorder.product.vo;

import java.math.BigDecimal;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class DishSkuVO {
    private Long skuId;
    private String skuKey;
    private String skuName;
    private BigDecimal price;
    /** 配置值，空值表示继承菜品包装费。 */
    private BigDecimal packagingFee;
    private BigDecimal originalPrice;
    private Integer status;

}
