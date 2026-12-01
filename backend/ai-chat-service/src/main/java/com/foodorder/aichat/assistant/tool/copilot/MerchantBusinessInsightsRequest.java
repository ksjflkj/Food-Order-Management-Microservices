package com.foodorder.aichat.assistant.tool.copilot;

import jakarta.validation.constraints.Positive;
import org.springframework.ai.tool.annotation.ToolParam;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class MerchantBusinessInsightsRequest {
    @Getter
    public enum Focus {
        OVERVIEW,
        DISHES,
        ACTIVITY
    }

    @ToolParam(required = false, description = "限定本人名下的门店ID；省略时使用当前选择范围或全部门店")
    @Positive
    private Long merchantId;

    @ToolParam(required = false, description = "分析重点：OVERVIEW 经营全貌，DISHES 热销与低库存，ACTIVITY 活动建议草稿；省略时为 OVERVIEW")
    private Focus focus = Focus.OVERVIEW;

    @ToolParam(required = false, description = "统计周期，仅支持7或30天，省略时为7")
    private Integer days = 7;

}
