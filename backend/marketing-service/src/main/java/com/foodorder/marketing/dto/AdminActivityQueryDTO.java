package com.foodorder.marketing.dto;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class AdminActivityQueryDTO {
    private String name;
    private Long merchantId;
    private String runtimeStatus;
    private Long current = 1L;
    private Long size = 10L;

}
