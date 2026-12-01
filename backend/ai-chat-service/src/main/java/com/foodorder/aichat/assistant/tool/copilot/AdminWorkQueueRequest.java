package com.foodorder.aichat.assistant.tool.copilot;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.ai.tool.annotation.ToolParam;

public class AdminWorkQueueRequest {
    public enum Focus {
        ALL,
        MERCHANT_REVIEW,
        WITHDRAW,
        REVIEW,
        SECKILL,
        NOTIFICATION
    }

    @ToolParam(required = false, description = "待办范围，默认ALL；可选商家审核、提现、评价、秒杀或通知")
    private Focus focus = Focus.ALL;

    @ToolParam(required = false, description = "每类最多返回10条，默认5")
    @Min(1)
    @Max(10)
    private Integer limit = 5;

    public Focus getFocus() { return focus; }
    public void setFocus(Focus focus) { this.focus = focus; }
    public Integer getLimit() { return limit; }
    public void setLimit(Integer limit) { this.limit = limit; }
}
