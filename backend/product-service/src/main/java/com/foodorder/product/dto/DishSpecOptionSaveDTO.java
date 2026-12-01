package com.foodorder.product.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class DishSpecOptionSaveDTO {
    private Long id;
    @NotBlank(message = "规格项名称不能为空")
    @Size(max = 50, message = "规格项名称不能超过50个字符")
    private String name;
    private Integer sortOrder;

}
