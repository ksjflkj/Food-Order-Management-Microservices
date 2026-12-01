package com.foodorder.aichat.assistant.tool.copilot;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Positive;
import org.springframework.ai.tool.annotation.ToolParam;

public class MerchantCatalogHealthRequest {
    public enum Issue {
        OUT_OF_STOCK, LOW_STOCK, OFF_SALE, MISSING_IMAGE, UNCATEGORIZED
    }

    @ToolParam(required = false, description = "限定本人名下的门店ID；省略时使用当前选择范围或全部门店")
    @Positive
    private Long merchantId;

    @ToolParam(required = false, description = "只查看一种目录问题；查询全部健康度时省略")
    private Issue issue;

    @ToolParam(required = false, description = "问题菜品明细条数，范围1到10，省略时为10")
    @Min(1)
    @Max(10)
    private Integer limit = 10;

    public Long getMerchantId() { return merchantId; }
    public void setMerchantId(Long merchantId) { this.merchantId = merchantId; }
    public Issue getIssue() { return issue; }
    public void setIssue(Issue issue) { this.issue = issue; }
    public Integer getLimit() { return limit; }
    public void setLimit(Integer limit) { this.limit = limit; }
}
