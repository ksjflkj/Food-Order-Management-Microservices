package com.foodorder.product.vo;

import java.util.ArrayList;
import java.util.List;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class DishSpecGroupVO {
    private Long id;
    private String name;
    private Integer sortOrder;
    private List<DishSpecOptionVO> options = new ArrayList<>();

}
