package com.foodorder.merchant.dto;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class AdminMerchantQueryDTO {
    private String shopName;
    private Integer status;
    private Long current = 1L;
    private Long size = 10L;

}
