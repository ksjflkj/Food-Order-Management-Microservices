package com.foodorder.aichat.assistant.tool.read;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.ai.tool.annotation.ToolParam;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class UserOrdersRequest {
    @ToolParam(required = false, description = "真实订单状态；查询最近全部订单时省略")
    @Size(max = 30)
    private String status;

    @ToolParam(required = false, description = "返回条数，范围1到10，省略时为5")
    @NotNull
    @Min(1)
    @Max(10)
    private Integer limit = 5;

}
