package com.foodorder.aichat.assistant.tool.catalog;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import org.springframework.ai.tool.annotation.ToolParam;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class SearchMerchantsRequest {
    @ToolParam(required = false, description = "商家名称关键词；查询商家列表时可省略")
    @Size(max = 50)
    private String keyword;

    @ToolParam(required = false, description = "返回条数，范围1到10，省略时为5")
    @Min(1)
    @Max(10)
    private Integer limit = 5;

}
