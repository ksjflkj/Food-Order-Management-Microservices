package com.foodorder.aichat.client;

import com.foodorder.common.result.Result;
import com.foodorder.aichat.client.dto.AfterSaleWorkbenchDTO;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.*;

@FeignClient(name="order-service",contextId="assistantAfterSaleWorkbenchClient")
public interface AfterSaleWorkbenchClient {
    @GetMapping("/internal/order/assistant/{scope}/after-sale-queue")
    Result<AfterSaleWorkbenchDTO> query(@PathVariable("scope") String scope,@RequestParam("actorId") Long actorId,
            @RequestParam("actorRole") String role,@RequestParam(value="merchantId",required=false) Long merchantId,
            @RequestParam("phase") String phase,@RequestParam("current") Long current,@RequestParam("size") Long size);
}
