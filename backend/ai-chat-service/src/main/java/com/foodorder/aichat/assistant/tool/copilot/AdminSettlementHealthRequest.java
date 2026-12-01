package com.foodorder.aichat.assistant.tool.copilot;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.ai.tool.annotation.ToolParam;

public class AdminSettlementHealthRequest {
    @ToolParam(required = false, description = "最多返回10条脱敏资金记录，默认5")
    @Min(1) @Max(10) private Integer recentLimit = 5;

    public Integer getRecentLimit() { return recentLimit; }
    public void setRecentLimit(Integer recentLimit) { this.recentLimit = recentLimit; }
}
