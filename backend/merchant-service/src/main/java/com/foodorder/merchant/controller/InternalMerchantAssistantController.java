package com.foodorder.merchant.controller;

import com.foodorder.common.result.Result;
import com.foodorder.merchant.service.MerchantAssistantQueryService;
import com.foodorder.merchant.vo.MerchantAssistantSettlementSummaryVO;
import com.foodorder.merchant.vo.MerchantAssistantStoreVO;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/internal/merchant/assistant/owners/{actorId}")
public class InternalMerchantAssistantController {
    private final MerchantAssistantQueryService merchantAssistantQueryService;

    public InternalMerchantAssistantController(MerchantAssistantQueryService merchantAssistantQueryService) {
        this.merchantAssistantQueryService = merchantAssistantQueryService;
    }

    @GetMapping("/stores")
    public Result<List<MerchantAssistantStoreVO>> stores(@PathVariable Long actorId) {
        return Result.success(merchantAssistantQueryService.listOwnedStores(actorId));
    }

    @GetMapping("/stores/page")
    public Result<List<MerchantAssistantStoreVO>> storesPage(
            @PathVariable Long actorId,
            @RequestParam(defaultValue = "0") Long afterId,
            @RequestParam(defaultValue = "100") Integer limit
    ) {
        return Result.success(merchantAssistantQueryService.listOwnedStoresPage(actorId, afterId, limit));
    }

    @GetMapping("/settlement-summary")
    public Result<MerchantAssistantSettlementSummaryVO> settlementSummary(
            @PathVariable Long actorId,
            @RequestParam(required = false) Long merchantId,
            @RequestParam(defaultValue = "30") Integer days,
            @RequestParam(defaultValue = "5") Integer recentLimit
    ) {
        return Result.success(merchantAssistantQueryService.getSettlementSummary(
                actorId, merchantId, days, recentLimit
        ));
    }
}
