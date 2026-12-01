package com.foodorder.order.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class AssistantMerchantSalesTrendQueryDTO {
    @Positive(message = "商家ID必须大于0")
    private Long merchantId;
    @Pattern(regexp = "^(7|30)$", message = "趋势周期仅支持7天或30天")
    private String days = "7";
    private Boolean comparePrevious = Boolean.TRUE;
    @Min(value = 1, message = "热销菜数量至少为1")
    @Max(value = 5, message = "热销菜数量不能超过5")
    private Integer topLimit = 5;

}
