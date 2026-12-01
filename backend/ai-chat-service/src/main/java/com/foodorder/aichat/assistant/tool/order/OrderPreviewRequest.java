package com.foodorder.aichat.assistant.tool.order;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.ai.tool.annotation.ToolParam;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class OrderPreviewRequest {
    @ToolParam(required = false, description = "新计价配送订单传 DELIVERY，先展示服务端费用再由用户确认；旧协议省略，不支持自提")
    @Pattern(regexp = "DELIVERY")
    private String fulfillmentMode;
    @ToolParam(description = "用户明确选择的收货地址ID")
    @NotNull
    @Positive
    private Long addressId;

    @ToolParam(required = false, description = "用户明确选择的优惠券ID；不使用优惠券时省略")
    @Positive
    private Long couponId;

    @ToolParam(required = false, description = "订单备注，最多200个字符；没有备注时省略")
    @Size(max = 200)
    private String remark;

}
