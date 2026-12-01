package com.foodorder.wallet.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class WalletPayDTO {
    @NotNull(message = "用户ID不能为空")
    private Long userId;
    @NotNull(message = "支付金额不能为空")
    @DecimalMin(value = "0.01", message = "支付金额必须大于0")
    @Digits(integer = 10, fraction = 2, message = "支付金额最多10位整数和2位小数")
    private BigDecimal amount;
    @NotBlank(message = "业务类型不能为空")
    @Size(max = 64, message = "业务类型长度不能超过64个字符")
    private String bizType;
    @NotBlank(message = "业务单号不能为空")
    @Size(max = 64, message = "业务单号长度不能超过64个字符")
    private String bizNo;
    @NotBlank(message = "请求号不能为空")
    @Size(max = 128, message = "请求号长度不能超过128个字符")
    private String requestNo;
    @Size(max = 255, message = "备注长度不能超过255个字符")
    private String remark;

}
