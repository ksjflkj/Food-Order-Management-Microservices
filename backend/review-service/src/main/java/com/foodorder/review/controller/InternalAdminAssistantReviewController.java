package com.foodorder.review.controller;

import com.foodorder.common.exception.BusinessException;
import com.foodorder.common.result.Result;
import com.foodorder.review.service.AdminAssistantReviewQueryService;
import com.foodorder.review.vo.AdminAssistantReviewModerationQueueVO;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/internal/review/assistant/admin")
public class InternalAdminAssistantReviewController {
    private final AdminAssistantReviewQueryService queryService;

    public InternalAdminAssistantReviewController(AdminAssistantReviewQueryService queryService) {
        this.queryService = queryService;
    }

    @GetMapping("/moderation-queue")
    public Result<AdminAssistantReviewModerationQueueVO> moderationQueue(
            @RequestParam("actorId") Long actorId,
            @RequestParam("actorRole") String actorRole,
            @RequestParam(value = "limit", defaultValue = "10") Integer limit
    ) {
        requireAdmin(actorId, actorRole);
        return Result.success(queryService.moderationQueue(limit));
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
