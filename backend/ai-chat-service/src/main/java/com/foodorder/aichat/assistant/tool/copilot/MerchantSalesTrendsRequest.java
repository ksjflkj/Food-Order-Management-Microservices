package com.foodorder.aichat.assistant.tool.copilot;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Positive;
import org.springframework.ai.tool.annotation.ToolParam;

public class MerchantSalesTrendsRequest {
    @ToolParam(required = false, description = "限定本人名下的门店ID；省略时使用当前选择范围或全部门店")
    @Positive
    private Long merchantId;

    @ToolParam(required = false, description = "统计周期，仅支持7或30天，省略时为7")
    private Integer days = 7;

    @ToolParam(required = false, description = "是否对比上一等长周期，省略时为true")
    private Boolean comparePrevious = true;

    @ToolParam(required = false, description = "热销菜品条数，范围1到5，省略时为5")
    @Min(1)
    @Max(5)
    private Integer topLimit = 5;

    public Long getMerchantId() { return merchantId; }
    public void setMerchantId(Long merchantId) { this.merchantId = merchantId; }
    public Integer getDays() { return days; }
    public void setDays(Integer days) { this.days = days; }
    public Boolean getComparePrevious() { return comparePrevious; }
    public void setComparePrevious(Boolean comparePrevious) { this.comparePrevious = comparePrevious; }
    public Integer getTopLimit() { return topLimit; }
    public void setTopLimit(Integer topLimit) { this.topLimit = topLimit; }
}
