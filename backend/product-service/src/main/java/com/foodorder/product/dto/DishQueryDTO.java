package com.foodorder.product.dto;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class DishQueryDTO {
    private Long merchantId;
    private String name;
    private Integer status;
    private Long current = 1L;
    private Long size = 10L;
    private Long page;
    private Long pageSize;

    public Long getCurrent() {
        return page != null ? page : current;
    }

    public Long getSize() {
        return pageSize != null ? pageSize : size;
    }

}
