package com.foodorder.aichat.client;

import com.foodorder.aichat.client.dto.AdminAssistantUnreadSummaryDTO;
import com.foodorder.common.result.Result;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

@FeignClient(name = "notification-service", contextId = "adminNotificationAssistantClient")
public interface AdminNotificationAssistantClient {
    @GetMapping("/internal/notification/assistant/admin/unread-summary")
    Result<AdminAssistantUnreadSummaryDTO> unreadSummary(
            @RequestParam("actorId") Long actorId,
            @RequestParam("actorRole") String actorRole,
            @RequestParam("limit") Integer limit
    );
}
