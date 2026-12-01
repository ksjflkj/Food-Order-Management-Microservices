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
public class WalletRechargeDTO {
    @NotNull(message = "充值金额不能为空")
    @DecimalMin(value = "0.01", message = "充值金额必须大于0")
    @Digits(integer = 10, fraction = 2, message = "充值金额最多10位整数和2位小数")
    private BigDecimal amount;
    // 上限 64 而非库字段的 128：服务端会把该值收进 USER_RECHARGE_{userId}_ 命名空间后才落库，
    // 需为前缀与 userId 预留余量。详见 WalletServiceImpl#scopedRechargeRequestNo。
    @NotBlank(message = "请求号不能为空")
    @Size(max = 64, message = "请求号长度不能超过64个字符")
    private String requestNo;
    @Size(max = 255, message = "备注长度不能超过255个字符")
    private String remark;

}
