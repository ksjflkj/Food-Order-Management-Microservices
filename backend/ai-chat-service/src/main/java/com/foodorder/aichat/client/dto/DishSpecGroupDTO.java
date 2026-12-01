package com.foodorder.aichat.client.dto;

import java.util.List;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class DishSpecGroupDTO {
    private Long id;
    private String name;
    private Integer sortOrder;
    private List<DishSpecOptionDTO> options;

}
