package com.foodorder.aichat.assistant.tool.copilot;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Positive;
import org.springframework.ai.tool.annotation.ToolParam;

public class MerchantOrderWorkbenchRequest {
    public enum Focus {
        ALL, PENDING_ACCEPTANCE, PREPARING, READY, REFUND_REVIEW
    }

    @ToolParam(required = false, description = "限定本人名下的门店ID；省略时使用当前选择范围或全部门店")
    @Positive
    private Long merchantId;

    @ToolParam(required = false, description = "待处理重点；省略时为ALL")
    private Focus focus = Focus.ALL;

    @ToolParam(required = false, description = "订单明细条数，范围1到10，省略时为5")
    @Min(1)
    @Max(10)
    private Integer limit = 5;

    public Long getMerchantId() { return merchantId; }
    public void setMerchantId(Long merchantId) { this.merchantId = merchantId; }
    public Focus getFocus() { return focus; }
    public void setFocus(Focus focus) { this.focus = focus; }
    public Integer getLimit() { return limit; }
    public void setLimit(Integer limit) { this.limit = limit; }
}
