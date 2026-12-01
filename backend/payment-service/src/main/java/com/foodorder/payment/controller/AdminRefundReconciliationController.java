package com.foodorder.payment.controller;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.foodorder.common.constant.SecurityConstants;
import com.foodorder.common.result.Result;
import com.foodorder.payment.service.impl.RefundReconciliationService;
import com.foodorder.payment.vo.RefundReconciliationVO;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import static com.foodorder.common.security.RequestIdentity.requireAdmin;

@RestController
@RequestMapping("/api/payments/admin/orders/{orderId}/refunds-v2/reconciliation")
public class AdminRefundReconciliationController {
    private final RefundReconciliationService service;

    public AdminRefundReconciliationController(RefundReconciliationService service) {
        this.service = service;
    }

    @GetMapping
    public Result<Page<RefundReconciliationVO>> page(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long actor,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false)
                    String role,
            @PathVariable Long orderId,
            @RequestParam(defaultValue = "1") Long current,
            @RequestParam(defaultValue = "10") Long size) {
        requireAdmin(actor, role);
        return Result.success(service.page(orderId, current, size));
    }

    @PostMapping
    public Result<Integer> reconcile(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long actor,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false)
                    String role,
            @PathVariable Long orderId) {
        requireAdmin(actor, role);
        return Result.success(service.reconcile(orderId));
    }
}
