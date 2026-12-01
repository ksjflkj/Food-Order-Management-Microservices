package com.foodorder.product.controller;

import com.foodorder.common.result.Result;
import com.foodorder.product.service.MerchantCatalogHealthService;
import com.foodorder.product.vo.MerchantCatalogHealthVO;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/internal/product/assistant/merchants")
public class InternalProductCopilotController {
    private final MerchantCatalogHealthService merchantCatalogHealthService;

    public InternalProductCopilotController(MerchantCatalogHealthService merchantCatalogHealthService) {
        this.merchantCatalogHealthService = merchantCatalogHealthService;
    }

    @GetMapping("/catalog-health")
    public Result<MerchantCatalogHealthVO> catalogHealth(
            @RequestParam Long actorId,
            @RequestParam(required = false) Long merchantId,
            @RequestParam(required = false) String issue,
            @RequestParam(required = false) Integer limit
    ) {
        return Result.success(merchantCatalogHealthService.getHealth(actorId, merchantId, issue, limit));
    }
}
