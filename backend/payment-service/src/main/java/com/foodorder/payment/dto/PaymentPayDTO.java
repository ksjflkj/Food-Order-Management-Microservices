package com.foodorder.payment.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class PaymentPayDTO {
    @NotNull(message = "订单ID不能为空")
    private Long orderId;
    @Size(max = 30, message = "支付渠道长度不能超过30个字符")
    private String channel;
    @Size(max = 100, message = "请求号长度不能超过100个字符")
    private String requestNo;

}
