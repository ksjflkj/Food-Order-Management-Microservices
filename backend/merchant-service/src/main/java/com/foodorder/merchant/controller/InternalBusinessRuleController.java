package com.foodorder.merchant.controller;

import com.foodorder.common.result.Result;
import com.foodorder.merchant.service.MerchantBusinessRuleService;
import com.foodorder.merchant.vo.BusinessEligibilityVO;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;

@RestController
@RequestMapping("/internal/merchant")
public class InternalBusinessRuleController {
    private final MerchantBusinessRuleService service;
    public InternalBusinessRuleController(MerchantBusinessRuleService service) { this.service = service; }

    @GetMapping("/{merchantId}/business-eligibility")
    public Result<BusinessEligibilityVO> eligibility(@PathVariable Long merchantId, @RequestParam String mode,
                                                    @RequestParam(required = false) String areaCode,
                                                    @RequestParam BigDecimal goodsAmount) {
        return Result.success(service.eligibility(merchantId, mode, areaCode, goodsAmount));
    }
}
