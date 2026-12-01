package com.foodorder.merchant.dto;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class MerchantWithdrawQueryDTO {
    private Long current = 1L;
    private Long size = 10L;
    private Long merchantId;
    private String status;
    private String queue;

}
