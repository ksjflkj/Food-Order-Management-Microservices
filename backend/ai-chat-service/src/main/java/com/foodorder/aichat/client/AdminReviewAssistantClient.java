package com.foodorder.aichat.client;

import com.foodorder.aichat.client.dto.AdminAssistantReviewModerationQueueDTO;
import com.foodorder.common.result.Result;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

@FeignClient(name = "review-service", contextId = "adminReviewAssistantClient")
public interface AdminReviewAssistantClient {
    @GetMapping("/internal/review/assistant/admin/moderation-queue")
    Result<AdminAssistantReviewModerationQueueDTO> moderationQueue(
            @RequestParam("actorId") Long actorId,
            @RequestParam("actorRole") String actorRole,
            @RequestParam("limit") Integer limit
    );
}
