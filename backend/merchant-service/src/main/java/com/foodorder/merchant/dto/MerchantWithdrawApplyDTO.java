package com.foodorder.merchant.dto;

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
public class MerchantWithdrawApplyDTO {
    @NotNull(message = "商家ID不能为空")
    private Long merchantId;
    @NotNull(message = "提现金额不能为空")
    @DecimalMin(value = "0.01", message = "提现金额必须大于0")
    @Digits(integer = 8, fraction = 2, message = "提现金额最多8位整数和2位小数")
    private BigDecimal amount;
    @NotBlank(message = "收款人不能为空")
    @Size(max = 50, message = "收款人不能超过50个字符")
    private String accountName;
    @NotBlank(message = "收款账号不能为空")
    @Size(max = 80, message = "收款账号不能超过80个字符")
    private String accountNo;
    @NotBlank(message = "开户行不能为空")
    @Size(max = 100, message = "开户行不能超过100个字符")
    private String bankName;

}
