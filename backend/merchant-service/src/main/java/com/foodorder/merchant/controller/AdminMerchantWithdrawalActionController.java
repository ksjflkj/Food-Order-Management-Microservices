package com.foodorder.merchant.controller;

import com.foodorder.common.constant.SecurityConstants;
import com.foodorder.common.result.Result;
import com.foodorder.merchant.service.impl.MerchantWithdrawalCoordinator;
import com.foodorder.merchant.vo.MerchantWithdrawReviewResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import static com.foodorder.common.security.RequestIdentity.requireAdmin;

@RestController
@RequestMapping("/api/admin/merchant/settlement/withdraws")
public class AdminMerchantWithdrawalActionController {
    private final MerchantWithdrawalCoordinator coordinator;

    public AdminMerchantWithdrawalActionController(MerchantWithdrawalCoordinator coordinator) {
        this.coordinator = coordinator;
    }

    @GetMapping("/{id}/actions/{requestNo}")
    public Result<MerchantWithdrawReviewResult> action(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false)
                    String role,
            @PathVariable Long id,
            @PathVariable String requestNo) {
        requireAdmin(userId, role);
        return Result.success(coordinator.findAction(userId, id, requestNo));
    }
}
