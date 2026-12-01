package com.foodorder.aichat.client;

import com.foodorder.aichat.client.dto.AssistantActivityDTO;
import com.foodorder.aichat.client.dto.AssistantCouponDTO;
import com.foodorder.common.result.Result;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;

@FeignClient(name = "marketing-service", contextId = "assistantMarketingClient")
public interface MarketingAssistantClient {
    @GetMapping("/internal/marketing/assistant/users/{userId}/coupons")
    Result<List<AssistantCouponDTO>> coupons(
            @PathVariable("userId") Long userId,
            @RequestParam("limit") Integer limit
    );

    @GetMapping("/internal/marketing/assistant/activities")
    Result<List<AssistantActivityDTO>> activities(
            @RequestParam(value = "merchantId", required = false) Long merchantId,
            @RequestParam("limit") Integer limit
    );
}
