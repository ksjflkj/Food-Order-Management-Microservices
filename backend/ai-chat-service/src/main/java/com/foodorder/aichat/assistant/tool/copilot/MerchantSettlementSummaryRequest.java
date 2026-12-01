package com.foodorder.aichat.assistant.tool.copilot;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Positive;
import org.springframework.ai.tool.annotation.ToolParam;

public class MerchantSettlementSummaryRequest {
    @ToolParam(required = false, description = "限定本人名下的门店ID；省略时使用当前选择范围或全部门店")
    @Positive
    private Long merchantId;

    @ToolParam(required = false, description = "统计周期天数，只允许7、30或90，省略时为30")
    @Min(7)
    @Max(90)
    private Integer days = 30;

    @ToolParam(required = false, description = "近期记录条数，范围1到5，省略时为5")
    @Min(1)
    @Max(5)
    private Integer recentLimit = 5;

    public Long getMerchantId() { return merchantId; }
    public void setMerchantId(Long merchantId) { this.merchantId = merchantId; }
    public Integer getDays() { return days; }
    public void setDays(Integer days) { this.days = days; }
    public Integer getRecentLimit() { return recentLimit; }
    public void setRecentLimit(Integer recentLimit) { this.recentLimit = recentLimit; }
}
