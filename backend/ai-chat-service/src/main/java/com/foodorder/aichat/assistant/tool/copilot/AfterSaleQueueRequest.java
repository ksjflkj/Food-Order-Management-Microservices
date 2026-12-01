package com.foodorder.aichat.assistant.tool.copilot;

import jakarta.validation.constraints.*;
import org.springframework.ai.tool.annotation.ToolParam;

public record AfterSaleQueueRequest(@ToolParam(required=false,description="门店ID，商家只可查询本人已授权门店") @Positive Long merchantId,
        @ToolParam(required=false,description="ALL、MERCHANT、PLATFORM、EXECUTION、RECOVERY、CLOSED") @Pattern(regexp="ALL|MERCHANT|PLATFORM|EXECUTION|RECOVERY|CLOSED") String phase,
        @ToolParam(required=false,description="最多返回10条") @Min(1) @Max(10) Integer limit) {}
