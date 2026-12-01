package com.foodorder.aichat.assistant.tool.copilot;

import jakarta.validation.constraints.Positive;
import org.springframework.ai.tool.annotation.ToolParam;

public class MerchantOrderDetailRequest {
    @ToolParam(required = false, description = "订单ID；当前正在查看商家订单详情页时可省略")
    @Positive
    private Long orderId;

    public Long getOrderId() { return orderId; }
    public void setOrderId(Long orderId) { this.orderId = orderId; }
}
