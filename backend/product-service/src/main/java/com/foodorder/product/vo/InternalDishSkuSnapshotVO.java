package com.foodorder.product.vo;

import java.math.BigDecimal;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class InternalDishSkuSnapshotVO {
    private Long skuId;
    private String skuKey;
    private String skuName;
    private BigDecimal price;
    /** 已解析继承后的每件包装费。 */
    private BigDecimal packagingFee;
    private BigDecimal originalPrice;
    private Integer status;

}
