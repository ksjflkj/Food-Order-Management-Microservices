package com.foodorder.merchant.dto;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class UserMerchantQueryDTO {
    private String shopName;
    private Long current = 1L;
    private Long size = 10L;

}
