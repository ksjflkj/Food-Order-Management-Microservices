package com.foodorder.product.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class DishSkuSaveDTO {
    private Long id;
    @NotBlank(message = "SKU唯一键不能为空")
    @Size(max = 255, message = "SKU唯一键不能超过255个字符")
    private String skuKey;
    @NotBlank(message = "SKU名称不能为空")
    @Size(max = 255, message = "SKU名称不能超过255个字符")
    private String skuName;
    @NotNull(message = "SKU价格不能为空")
    @DecimalMin(value = "0.01", message = "SKU价格必须大于0")
    private BigDecimal price;
    @DecimalMin(value = "0.00", message = "SKU包装费不能为负数")
    @Digits(integer = 8, fraction = 2, message = "SKU包装费最多8位整数和2位小数")
    private BigDecimal packagingFee;
    @DecimalMin(value = "0.01", message = "SKU原价必须大于0")
    private BigDecimal originalPrice;
    private Integer status;

}
