package com.foodorder.product.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class DishCategorySaveDTO {
    private Long id;
    @NotNull(message = "商家ID不能为空")
    private Long merchantId;
    @NotBlank(message = "分类名称不能为空")
    @Size(max = 50, message = "分类名称不能超过50个字符")
    private String name;
    @Min(value = 0, message = "排序值不能为负数")
    private Integer sortOrder;

}
