package com.foodorder.merchant.controller;

import com.foodorder.common.result.Result;
import com.foodorder.merchant.service.AdminAssistantMerchantQueryService;
import com.foodorder.merchant.vo.AdminAssistantMerchantReviewQueueVO;
import com.foodorder.merchant.vo.AdminAssistantSettlementHealthVO;
import com.foodorder.merchant.vo.AdminAssistantWithdrawQueueVO;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import static com.foodorder.common.security.RequestIdentity.requireAdmin;

@RestController
@RequestMapping("/internal/merchant/assistant/admin")
public class InternalMerchantAdminAssistantController {
    private final AdminAssistantMerchantQueryService queryService;

    public InternalMerchantAdminAssistantController(AdminAssistantMerchantQueryService queryService) {
        this.queryService = queryService;
    }

    @GetMapping("/merchant-review-queue")
    public Result<AdminAssistantMerchantReviewQueueVO> merchantReviewQueue(
            @RequestParam Long actorId,
            @RequestParam String actorRole,
            @RequestParam(defaultValue = "5") Integer limit
    ) {
        requireAdmin(actorId, actorRole);
        return Result.success(queryService.merchantReviewQueue(limit));
    }

    @GetMapping("/withdraw-queue")
    public Result<AdminAssistantWithdrawQueueVO> withdrawQueue(
            @RequestParam Long actorId,
            @RequestParam String actorRole,
            @RequestParam(defaultValue = "5") Integer limit
    ) {
        requireAdmin(actorId, actorRole);
        return Result.success(queryService.withdrawQueue(limit));
    }

    @GetMapping("/settlement-health")
    public Result<AdminAssistantSettlementHealthVO> settlementHealth(
            @RequestParam Long actorId,
            @RequestParam String actorRole,
            @RequestParam(defaultValue = "5") Integer recentLimit
    ) {
        requireAdmin(actorId, actorRole);
        return Result.success(queryService.settlementHealth(recentLimit));
    }
}
