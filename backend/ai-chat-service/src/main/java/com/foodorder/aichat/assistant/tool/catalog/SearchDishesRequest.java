package com.foodorder.aichat.assistant.tool.catalog;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import org.springframework.ai.tool.annotation.ToolParam;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class SearchDishesRequest {
    @ToolParam(required = false, description = "菜品名称关键词；查询热销或热门菜品时省略")
    @Size(max = 50)
    private String keyword;

    @ToolParam(required = false, description = "限定商家ID；查询全平台菜品时省略")
    @Positive
    private Long merchantId;

    @ToolParam(required = false, description = "限定菜品分类ID；不限定分类时省略")
    @Positive
    private Long categoryId;

    @ToolParam(required = false, description = "返回条数，范围1到10，省略时为5")
    @Min(1)
    @Max(10)
    private Integer limit = 5;

}
