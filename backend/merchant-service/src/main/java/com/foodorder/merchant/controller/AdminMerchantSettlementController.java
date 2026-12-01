package com.foodorder.merchant.controller;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.foodorder.common.constant.SecurityConstants;
import com.foodorder.common.result.Result;
import com.foodorder.merchant.dto.MerchantWithdrawQueryDTO;
import com.foodorder.merchant.dto.MerchantWithdrawReviewDTO;
import com.foodorder.merchant.service.MerchantSettlementService;
import com.foodorder.merchant.vo.AdminSettlementSummaryVO;
import com.foodorder.merchant.vo.MerchantWithdrawVO;
import com.foodorder.merchant.vo.MerchantWithdrawReviewResult;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import static com.foodorder.common.security.RequestIdentity.requireAdmin;

@RestController
@RequestMapping("/api/admin/merchant/settlement")
public class AdminMerchantSettlementController {
    private final MerchantSettlementService merchantSettlementService;

    public AdminMerchantSettlementController(MerchantSettlementService merchantSettlementService) {
        this.merchantSettlementService = merchantSettlementService;
    }

    @GetMapping("/withdraws")
    public Result<Page<MerchantWithdrawVO>> withdraws(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false) String role,
            MerchantWithdrawQueryDTO query
    ) {
        requireAdmin(userId, role);
        return Result.success(merchantSettlementService.pageAdminWithdraws(query));
    }

    @GetMapping("/summary")
    public Result<AdminSettlementSummaryVO> summary(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false) String role
    ) {
        requireAdmin(userId, role);
        return Result.success(merchantSettlementService.getAdminSummary());
    }

    @PostMapping("/withdraw/approve")
    public Result<MerchantWithdrawReviewResult> approve(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false) String role,
            @Valid @RequestBody MerchantWithdrawReviewDTO dto
    ) {
        requireAdmin(userId, role);
        return Result.success(merchantSettlementService.reviewWithdraw(userId, dto, true));
    }

    @PostMapping("/withdraw/reject")
    public Result<MerchantWithdrawReviewResult> reject(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false) String role,
            @Valid @RequestBody MerchantWithdrawReviewDTO dto
    ) {
        requireAdmin(userId, role);
        return Result.success(merchantSettlementService.reviewWithdraw(userId, dto, false));
    }
}
