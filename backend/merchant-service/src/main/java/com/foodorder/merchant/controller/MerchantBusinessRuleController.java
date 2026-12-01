package com.foodorder.merchant.controller;

import com.foodorder.common.constant.SecurityConstants;
import com.foodorder.common.result.Result;
import com.foodorder.merchant.dto.BusinessRuleSaveDTO;
import com.foodorder.merchant.service.MerchantBusinessRuleService;
import com.foodorder.merchant.vo.BusinessRuleVO;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import static com.foodorder.common.security.RequestIdentity.requireUserId;

@RestController
@RequestMapping("/api/merchant/{merchantId}/business-rules")
public class MerchantBusinessRuleController {
    private final MerchantBusinessRuleService service;
    public MerchantBusinessRuleController(MerchantBusinessRuleService service) { this.service = service; }

    @GetMapping
    public Result<BusinessRuleVO> get(@RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
                                     @PathVariable Long merchantId) {
        return Result.success(service.getOwn(requireUserId(userId), merchantId));
    }

    @PutMapping
    public Result<BusinessRuleVO> save(@RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
                                      @PathVariable Long merchantId, @Valid @RequestBody BusinessRuleSaveDTO dto) {
        return Result.success(service.save(requireUserId(userId), merchantId, dto));
    }
}
