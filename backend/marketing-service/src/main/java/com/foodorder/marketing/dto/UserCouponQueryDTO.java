package com.foodorder.marketing.dto;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class UserCouponQueryDTO {
    private Long merchantId;
    private Boolean merchantOnly = false;
    private String status;
    private Long current = 1L;
    private Long size = 10L;

}
