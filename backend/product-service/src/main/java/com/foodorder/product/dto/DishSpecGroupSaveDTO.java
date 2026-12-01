package com.foodorder.product.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.List;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class DishSpecGroupSaveDTO {
    public static final int MAX_OPTIONS = 50;

    private Long id;
    @NotBlank(message = "规格组名称不能为空")
    @Size(max = 50, message = "规格组名称不能超过50个字符")
    private String name;
    private Integer sortOrder;
    @Valid
    @Size(max = MAX_OPTIONS, message = "每个规格组的选项不能超过50个")
    private List<DishSpecOptionSaveDTO> options;

}
