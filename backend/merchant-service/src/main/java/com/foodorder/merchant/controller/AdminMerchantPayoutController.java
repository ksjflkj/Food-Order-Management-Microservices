package com.foodorder.merchant.controller;

import com.foodorder.common.constant.SecurityConstants;
import com.foodorder.common.result.Result;
import com.foodorder.merchant.dto.MerchantPayoutActionDTO;
import com.foodorder.merchant.dto.MerchantPayoutEvidenceDTO;
import com.foodorder.merchant.dto.MerchantPayoutVerifyDTO;
import com.foodorder.merchant.service.impl.MerchantPayoutCoordinator;
import com.foodorder.merchant.vo.MerchantPayoutDetailVO;
import com.foodorder.merchant.vo.MerchantPayoutRecipientVO;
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
public class AdminMerchantPayoutController {
    private final MerchantPayoutCoordinator coordinator;

    public AdminMerchantPayoutController(MerchantPayoutCoordinator coordinator) {
        this.coordinator = coordinator;
    }

    @GetMapping("/{id}/payout")
    public Result<MerchantPayoutDetailVO> detail(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false)
                    String role,
            @PathVariable Long id) {
        requireAdmin(userId, role);
        return Result.success(coordinator.detail(userId, id));
    }

    @PostMapping("/{id}/payout/{action}")
    public Result<MerchantWithdrawReviewResult> action(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false)
                    String role,
            @PathVariable Long id,
            @PathVariable String action,
            @Valid @RequestBody MerchantPayoutActionDTO dto) {
        requireAdmin(userId, role);
        return Result.success(coordinator.act(userId, id, action, dto));
    }

    @PostMapping("/{id}/payout/recipient")
    public Result<MerchantPayoutRecipientVO> recipient(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false)
                    String role,
            @PathVariable Long id,
            @Valid @RequestBody MerchantPayoutActionDTO dto) {
        requireAdmin(userId, role);
        return Result.success(coordinator.recipient(userId, id, dto));
    }

    @PostMapping("/{id}/payout/evidence")
    public Result<MerchantWithdrawReviewResult> evidence(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false)
                    String role,
            @PathVariable Long id,
            @Valid @RequestBody MerchantPayoutEvidenceDTO dto) {
        requireAdmin(userId, role);
        return Result.success(coordinator.evidence(userId, id, dto));
    }

    @PostMapping("/{id}/payout/evidence/{evidenceId}/verify")
    public Result<MerchantWithdrawReviewResult> verify(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false)
                    String role,
            @PathVariable Long id,
            @PathVariable Long evidenceId,
            @Valid @RequestBody MerchantPayoutVerifyDTO dto) {
        requireAdmin(userId, role);
        return Result.success(coordinator.verify(userId, id, evidenceId, dto));
    }
}
