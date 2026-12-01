package com.foodorder.merchant.controller;

import com.foodorder.common.constant.SecurityConstants;
import com.foodorder.common.result.Result;
import com.foodorder.merchant.dto.MerchantWithdrawReconciliationDTO;
import com.foodorder.merchant.service.impl.MerchantWithdrawReconciliationService;
import com.foodorder.merchant.vo.MerchantPayoutRecipientVO;
import com.foodorder.merchant.vo.MerchantWithdrawReconciliationVO;
import com.foodorder.merchant.vo.MerchantWithdrawReviewResult;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import static com.foodorder.common.security.RequestIdentity.requireAdmin;

@RestController
@RequestMapping("/api/admin/merchant/settlement/withdraws")
public class AdminMerchantWithdrawReconciliationController {
    private final MerchantWithdrawReconciliationService service;

    public AdminMerchantWithdrawReconciliationController(
            MerchantWithdrawReconciliationService service) {
        this.service = service;
    }

    @GetMapping("/{id}/reconciliation")
    public Result<MerchantWithdrawReconciliationVO> detail(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false)
                    String role,
            @PathVariable Long id) {
        requireAdmin(userId, role);
        return Result.success(service.detail(userId, id));
    }

    @PostMapping("/{id}/reconciliation/{action}")
    public Result<MerchantWithdrawReviewResult> action(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false)
                    String role,
            @PathVariable Long id,
            @PathVariable String action,
            @Valid @RequestBody MerchantWithdrawReconciliationDTO dto) {
        requireAdmin(userId, role);
        return Result.success(service.act(userId, id, action, dto));
    }

    @PostMapping("/{id}/reconciliation/evidence")
    public Result<MerchantWithdrawReviewResult> evidence(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false)
                    String role,
            @PathVariable Long id,
            @Valid @RequestBody MerchantWithdrawReconciliationDTO dto) {
        requireAdmin(userId, role);
        return Result.success(service.evidence(userId, id, dto));
    }

    @PostMapping("/{id}/reconciliation/evidence/{evidenceId}/verify")
    public Result<MerchantWithdrawReviewResult> verify(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false)
                    String role,
            @PathVariable Long id,
            @PathVariable Long evidenceId,
            @Valid @RequestBody MerchantWithdrawReconciliationDTO dto) {
        requireAdmin(userId, role);
        return Result.success(service.verify(userId, id, evidenceId, dto));
    }

    @PostMapping("/{id}/reconciliation/recipient")
    public Result<MerchantPayoutRecipientVO> recipient(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false)
                    String role,
            @PathVariable Long id,
            @Valid @RequestBody MerchantWithdrawReconciliationDTO dto) {
        requireAdmin(userId, role);
        return Result.success(service.recipient(userId, id, dto));
    }
}
