package com.foodorder.payment.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class PaymentRefundDTO {
    @NotNull(message = "订单ID不能为空")
    private Long orderId;
    @Size(max = 100, message = "请求号长度不能超过100个字符")
    private String requestNo;
    @Size(max = 255, message = "退款原因长度不能超过255个字符")
    private String reason;

}
