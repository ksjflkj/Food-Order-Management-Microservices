package com.foodorder.aichat.assistant.tool.copilot;

import jakarta.validation.constraints.Positive;
import org.springframework.ai.tool.annotation.ToolParam;

public class MerchantShopStatusRequest {
    @ToolParam(required = false, description = "限定本人名下的门店ID；省略时使用当前选择范围或全部门店")
    @Positive
    private Long merchantId;

    public Long getMerchantId() { return merchantId; }
    public void setMerchantId(Long merchantId) { this.merchantId = merchantId; }
}
