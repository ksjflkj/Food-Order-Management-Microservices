package com.foodorder.order.dto;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class OrderQuoteDTO {
    @NotBlank(message = "履约方式不能为空")
    @Pattern(regexp = "DELIVERY|PICKUP", message = "履约方式必须为DELIVERY或PICKUP")
    private String fulfillmentMode;
    @Positive(message = "地址ID必须为正数")
    private Long addressId;
    @Positive(message = "优惠券ID必须为正数")
    private Long couponId;

    @AssertTrue(message = "配送报价必须选择收货地址")
    public boolean isAddressValid() { return !"DELIVERY".equals(fulfillmentMode) || addressId != null && addressId > 0; }
}
