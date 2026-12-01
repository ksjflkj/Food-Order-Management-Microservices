package com.foodorder.aichat.assistant.tool.read;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import org.springframework.ai.tool.annotation.ToolParam;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class ActivityQueryRequest {
    @ToolParam(required = false, description = "限定商家ID；查询平台及全部商家活动时省略")
    @Positive
    private Long merchantId;

    @ToolParam(required = false, description = "返回条数，范围1到10，省略时为5")
    @NotNull
    @Min(1)
    @Max(10)
    private Integer limit = 5;

}
