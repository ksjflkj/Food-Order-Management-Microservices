package com.foodorder.order.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class AssistantMerchantOrderWorkbenchQueryDTO {
    @Positive(message = "商家ID必须大于0")
    private Long merchantId;
    @Pattern(
            regexp = "(?i)^\\s*(ALL|PENDING_ACCEPTANCE|PREPARING|READY|REFUND_REVIEW)\\s*$",
            message = "工作台关注类型参数非法"
    )
    private String focus = "ALL";
    @Min(value = 1, message = "查询数量至少为1")
    @Max(value = 10, message = "查询数量不能超过10")
    private Integer limit = 5;

}
