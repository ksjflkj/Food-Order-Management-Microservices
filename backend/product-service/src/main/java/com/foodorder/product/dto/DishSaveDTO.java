package com.foodorder.product.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.util.List;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class DishSaveDTO {
    public static final int MAX_SPEC_GROUPS = 20;
    public static final int MAX_SKUS = 200;

    private Long id;
    @NotNull(message = "商家ID不能为空")
    private Long merchantId;
    @NotNull(message = "分类ID不能为空")
    private Long categoryId;
    @NotBlank(message = "菜品名称不能为空")
    @Size(max = 80, message = "菜品名称不能超过80个字符")
    private String name;
    @Size(max = 255, message = "图片地址不能超过255个字符")
    private String image;
    @NotNull(message = "价格不能为空")
    @DecimalMin(value = "0.01", message = "价格必须大于0")
    private BigDecimal price;
    @DecimalMin(value = "0.00", message = "包装费不能为负数")
    @Digits(integer = 8, fraction = 2, message = "包装费最多8位整数和2位小数")
    private BigDecimal packagingFee;
    @DecimalMin(value = "0.01", message = "原价必须大于0")
    private BigDecimal originalPrice;
    @Size(max = 500, message = "描述不能超过500个字符")
    private String description;
    @NotNull(message = "库存不能为空")
    @Min(value = 0, message = "库存不能为负数")
    private Integer stock;
    @Valid
    @Size(max = MAX_SPEC_GROUPS, message = "规格组数量不能超过20个")
    private List<DishSpecGroupSaveDTO> specGroups;

    @Valid
    @Size(max = MAX_SKUS, message = "SKU数量不能超过200个")
    private List<DishSkuSaveDTO> skus;

}
