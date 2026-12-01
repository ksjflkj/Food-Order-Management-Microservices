package com.foodorder.aichat.assistant.tool.copilot;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Positive;
import org.springframework.ai.tool.annotation.ToolParam;

public class MerchantReviewInsightsRequest {
    public enum Issue {
        ALL, LOW_RATING, PENDING_REPLY, FOLLOW_UP
    }

    @ToolParam(required = false, description = "限定本人名下的门店ID；省略时使用当前选择范围或全部门店")
    @Positive
    private Long merchantId;

    @ToolParam(required = false, description = "统计周期，仅支持7或30天，省略时为30")
    private Integer days = 30;

    @ToolParam(required = false, description = "评价筛选重点；省略时为ALL")
    private Issue issue = Issue.ALL;

    @ToolParam(required = false, description = "评价摘要条数，范围1到10，省略时为10")
    @Min(1)
    @Max(10)
    private Integer limit = 10;

    public Long getMerchantId() { return merchantId; }
    public void setMerchantId(Long merchantId) { this.merchantId = merchantId; }
    public Integer getDays() { return days; }
    public void setDays(Integer days) { this.days = days; }
    public Issue getIssue() { return issue; }
    public void setIssue(Issue issue) { this.issue = issue; }
    public Integer getLimit() { return limit; }
    public void setLimit(Integer limit) { this.limit = limit; }
}
