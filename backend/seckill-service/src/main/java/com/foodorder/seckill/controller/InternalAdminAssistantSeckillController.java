package com.foodorder.seckill.controller;

import com.foodorder.common.exception.BusinessException;
import com.foodorder.common.result.Result;
import com.foodorder.seckill.service.AdminAssistantSeckillQueryService;
import com.foodorder.seckill.vo.AdminAssistantSeckillReviewQueueVO;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/internal/seckill/assistant/admin")
public class InternalAdminAssistantSeckillController {
    private final AdminAssistantSeckillQueryService queryService;

    public InternalAdminAssistantSeckillController(AdminAssistantSeckillQueryService queryService) {
        this.queryService = queryService;
    }

    @GetMapping("/review-queue")
    public Result<AdminAssistantSeckillReviewQueueVO> reviewQueue(
            @RequestParam("actorId") Long actorId,
            @RequestParam("actorRole") String actorRole,
            @RequestParam(value = "limit", defaultValue = "10") Integer limit
    ) {
        requireAdmin(actorId, actorRole);
        return Result.success(queryService.reviewQueue(limit));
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
