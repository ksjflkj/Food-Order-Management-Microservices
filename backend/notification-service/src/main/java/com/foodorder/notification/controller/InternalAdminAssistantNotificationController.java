package com.foodorder.notification.controller;

import com.foodorder.common.exception.BusinessException;
import com.foodorder.common.result.Result;
import com.foodorder.notification.service.AdminAssistantNotificationQueryService;
import com.foodorder.notification.vo.AdminAssistantUnreadSummaryVO;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/internal/notification/assistant/admin")
public class InternalAdminAssistantNotificationController {
    private final AdminAssistantNotificationQueryService queryService;

    public InternalAdminAssistantNotificationController(AdminAssistantNotificationQueryService queryService) {
        this.queryService = queryService;
    }

    @GetMapping("/unread-summary")
    public Result<AdminAssistantUnreadSummaryVO> unreadSummary(
            @RequestParam("actorId") Long actorId,
            @RequestParam("actorRole") String actorRole,
            @RequestParam(value = "limit", defaultValue = "10") Integer limit
    ) {
        requireAdmin(actorId, actorRole);
        return Result.success(queryService.unreadSummary(limit));
    }

    private void requireAdmin(Long actorId, String actorRole) {
        if (actorId == null || actorId <= 0) {
            throw new BusinessException(401, "管理员身份无效或已过期");
        }
        if (!"ADMIN".equals(actorRole)) {
            throw new BusinessException(403, "无权操作");
        }
    }
}
