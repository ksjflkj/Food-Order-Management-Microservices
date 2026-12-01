package com.foodorder.aichat.client;

import com.foodorder.aichat.client.dto.AssistantMerchantDTO;
import com.foodorder.common.result.Result;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;

@FeignClient(name = "merchant-service", contextId = "assistantMerchantClient")
public interface MerchantAssistantClient {
    @GetMapping("/internal/merchant/assistant/search")
    Result<List<AssistantMerchantDTO>> search(
            @RequestParam(value = "keyword", required = false) String keyword,
            @RequestParam("limit") Integer limit
    );

    @GetMapping("/internal/merchant/assistant/{merchantId}")
    Result<AssistantMerchantDTO> detail(@PathVariable("merchantId") Long merchantId);
}
