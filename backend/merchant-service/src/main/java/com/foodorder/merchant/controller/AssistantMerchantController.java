package com.foodorder.merchant.controller;

import com.foodorder.common.result.Result;
import com.foodorder.merchant.service.InternalMerchantService;
import com.foodorder.merchant.vo.AssistantMerchantVO;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/internal/merchant/assistant")
public class AssistantMerchantController {
    private final InternalMerchantService internalMerchantService;

    public AssistantMerchantController(InternalMerchantService internalMerchantService) {
        this.internalMerchantService = internalMerchantService;
    }

    @GetMapping("/search")
    public Result<List<AssistantMerchantVO>> search(
            @RequestParam(value = "keyword", required = false) String keyword,
            @RequestParam(value = "limit", required = false) Integer limit
    ) {
        return Result.success(internalMerchantService.searchForAssistant(keyword, limit));
    }

    @GetMapping("/{merchantId}")
    public Result<AssistantMerchantVO> detail(@PathVariable Long merchantId) {
        return Result.success(internalMerchantService.getForAssistant(merchantId));
    }
}
