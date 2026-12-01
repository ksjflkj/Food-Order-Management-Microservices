package com.foodorder.merchant.dto;

import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class MerchantStatusDTO {
    @NotNull(message = "商家ID不能为空")
    private Long id;

    @NotNull(message = "状态不能为空")
    private Integer status;

}
