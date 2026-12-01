package com.foodorder.marketing.dto;

import jakarta.validation.constraints.DecimalMin;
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
public class PointExchangeItemSaveDTO {
    @NotBlank(message = "兑换项名称不能为空")
    @Size(max = 80, message = "兑换项名称不能超过80个字符")
    private String name;
    @NotBlank(message = "兑换项类型不能为空")
    @Size(max = 30, message = "兑换项类型不能超过30个字符")
    private String type;
    private Long couponId;
    @Size(max = 30, message = "优惠券类型不能超过30个字符")
    private String couponType;
    @DecimalMin(value = "0.01", message = "优惠券面值必须大于0")
    private BigDecimal couponValue;
    @DecimalMin(value = "0.00", message = "优惠券最低使用金额不能为负数")
    private BigDecimal couponMinAmount;
    @Size(max = 80, message = "商品名称不能超过80个字符")
    private String productName;
    @Size(max = 255, message = "商品图片不能超过255个字符")
    private String productImage;
    @Size(max = 500, message = "商品描述不能超过500个字符")
    private String productDescription;
    @NotNull(message = "积分成本不能为空")
    @Min(value = 1, message = "积分成本必须大于0")
    private Integer pointsCost;
    @NotNull(message = "库存不能为空")
    @Min(value = 0, message = "库存不能为负数")
    private Integer stock;
    @Min(value = 0, message = "每人限兑不能为负数")
    private Integer eachLimit;
    @NotNull(message = "开始时间不能为空")
    private LocalDateTime startTime;
    @NotNull(message = "结束时间不能为空")
    private LocalDateTime endTime;

}
