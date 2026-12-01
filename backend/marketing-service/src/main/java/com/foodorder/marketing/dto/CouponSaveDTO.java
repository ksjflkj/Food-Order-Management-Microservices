package com.foodorder.marketing.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class CouponSaveDTO {
    private Long merchantId;
    @NotBlank(message = "优惠券名称不能为空")
    @Size(max = 80, message = "优惠券名称不能超过80个字符")
    private String name;
    @NotBlank(message = "优惠券类型不能为空")
    @Size(max = 30, message = "优惠券类型不能超过30个字符")
    private String type;
    @NotNull(message = "优惠值不能为空")
    @DecimalMin(value = "0.01", message = "优惠值必须大于0")
    @Digits(integer = 8, fraction = 2, message = "优惠值最多8位整数和2位小数")
    private BigDecimal value;
    @DecimalMin(value = "0.00", message = "最低使用金额不能为负数")
    @Digits(integer = 8, fraction = 2, message = "最低使用金额最多8位整数和2位小数")
    private BigDecimal minAmount;
    @NotNull(message = "开始时间不能为空")
    private LocalDateTime startTime;
    @NotNull(message = "结束时间不能为空")
    private LocalDateTime endTime;
    @NotNull(message = "发放总量不能为空")
    @Min(value = 0, message = "发放总量不能为负数")
    private Integer totalCount;
    @Min(value = 1, message = "每人限领至少为1")
    private Integer eachLimit;

}
