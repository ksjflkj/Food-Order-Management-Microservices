package com.foodorder.payment.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class InternalPaymentPayDTO extends PaymentPayDTO {
    @NotBlank(message = "订单号不能为空")
    private String orderNo;
    @NotNull(message = "订单金额不能为空")
    private BigDecimal amount;
    @NotBlank(message = "订单状态不能为空")
    private String orderStatus;
    @NotNull(message = "订单过期时间不能为空")
    private LocalDateTime expireTime;

}
