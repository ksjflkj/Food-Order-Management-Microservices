package com.foodorder.aichat.client;

import com.foodorder.aichat.client.dto.AdminAssistantSeckillReviewQueueDTO;
import com.foodorder.common.result.Result;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

@FeignClient(name = "seckill-service", contextId = "adminSeckillAssistantClient")
public interface AdminSeckillAssistantClient {
    @GetMapping("/internal/seckill/assistant/admin/review-queue")
    Result<AdminAssistantSeckillReviewQueueDTO> reviewQueue(
            @RequestParam("actorId") Long actorId,
            @RequestParam("actorRole") String actorRole,
            @RequestParam("limit") Integer limit
    );
}
