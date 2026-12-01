package com.foodorder.merchant.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class SettlementOrderDTO {
    @NotBlank(message = "请求号不能为空")
    private String requestNo;
    @NotNull(message = "商家ID不能为空")
    private Long merchantId;
    @NotNull(message = "订单ID不能为空")
    private Long orderId;
    private String orderNo;
    @NotNull(message = "结算金额不能为空")
    @DecimalMin(value = "0.01", message = "结算金额必须大于0")
    private BigDecimal amount;

}
