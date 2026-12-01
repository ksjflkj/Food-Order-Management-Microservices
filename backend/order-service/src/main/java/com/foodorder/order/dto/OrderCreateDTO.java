package com.foodorder.order.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class OrderCreateDTO {
    @Positive(message = "地址ID必须为正数")
    private Long addressId;

    @NotBlank(message = "联系人不能为空")
    @Size(max = 50, message = "联系人不能超过50个字符")
    private String contactName;

    @NotBlank(message = "联系电话不能为空")
    @Pattern(regexp = "^1[3-9]\\d{9}$", message = "联系电话格式不正确")
    private String contactPhone;

    @Size(max = 255, message = "配送地址不能超过255个字符")
    private String deliveryAddress;

    @Size(max = 200, message = "备注不能超过200个字符")
    private String remark;
    private Long couponId;

    /**
     * 仅在新计价/经营规则路径显式传入；省略时保持旧配送下单契约，便于滚动发布。
     */
    @Pattern(regexp = "DELIVERY|PICKUP", message = "履约方式只能是配送或自提")
    private String fulfillmentMode;

    @Pattern(regexp = "Q[a-f0-9]{32}", message = "报价号格式不正确")
    private String quoteNo;

    @AssertTrue(message = "新计价订单必须提供报价号和履约方式")
    public boolean hasQuoteForPricing() {
        return fulfillmentMode == null ? quoteNo == null : quoteNo != null;
    }

    @AssertTrue(message = "配送订单必须提供地址")
    public boolean hasAddressForFulfillment() {
        if ("PICKUP".equals(fulfillmentMode)) {
            return true;
        }
        return addressId != null && addressId > 0
                && (fulfillmentMode != null || deliveryAddress != null && !deliveryAddress.isBlank());
    }

}
