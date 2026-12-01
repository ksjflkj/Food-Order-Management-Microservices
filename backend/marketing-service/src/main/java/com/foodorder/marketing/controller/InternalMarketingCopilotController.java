package com.foodorder.marketing.controller;

import com.foodorder.common.result.Result;
import com.foodorder.marketing.service.MerchantMarketingHealthService;
import com.foodorder.marketing.vo.MerchantMarketingHealthVO;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/internal/marketing/assistant/merchants")
public class InternalMarketingCopilotController {
    private final MerchantMarketingHealthService merchantMarketingHealthService;

    public InternalMarketingCopilotController(MerchantMarketingHealthService merchantMarketingHealthService) {
        this.merchantMarketingHealthService = merchantMarketingHealthService;
    }

    @GetMapping("/health")
    public Result<MerchantMarketingHealthVO> merchantHealth(
            @RequestParam Long actorId,
            @RequestParam(required = false) Long merchantId,
            @RequestParam(required = false) String issue,
            @RequestParam(required = false) Integer limit
    ) {
        return Result.success(merchantMarketingHealthService.getHealth(actorId, merchantId, issue, limit));
    }
}
