package com.foodorder.aichat.client;

import com.foodorder.aichat.client.dto.AdminAssistantMerchantReviewQueueDTO;
import com.foodorder.aichat.client.dto.AdminAssistantSettlementHealthDTO;
import com.foodorder.aichat.client.dto.AdminAssistantWithdrawQueueDTO;
import com.foodorder.common.result.Result;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

@FeignClient(name = "merchant-service", contextId = "adminMerchantAssistantClient")
public interface AdminMerchantAssistantClient {
    @GetMapping("/internal/merchant/assistant/admin/merchant-review-queue")
    Result<AdminAssistantMerchantReviewQueueDTO> merchantReviewQueue(
            @RequestParam("actorId") Long actorId,
            @RequestParam("actorRole") String actorRole,
            @RequestParam("limit") Integer limit
    );

    @GetMapping("/internal/merchant/assistant/admin/withdraw-queue")
    Result<AdminAssistantWithdrawQueueDTO> withdrawQueue(
            @RequestParam("actorId") Long actorId,
            @RequestParam("actorRole") String actorRole,
            @RequestParam("limit") Integer limit
    );

    @GetMapping("/internal/merchant/assistant/admin/settlement-health")
    Result<AdminAssistantSettlementHealthDTO> settlementHealth(
            @RequestParam("actorId") Long actorId,
            @RequestParam("actorRole") String actorRole,
            @RequestParam("recentLimit") Integer recentLimit
    );
}
