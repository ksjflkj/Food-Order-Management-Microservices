package com.foodorder.aichat.assistant.tool.read;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import org.springframework.ai.tool.annotation.ToolParam;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class CouponQueryRequest {
    @ToolParam(required = false, description = "返回条数，范围1到10，省略时为5")
    @NotNull
    @Min(1)
    @Max(10)
    private Integer limit = 5;

}
