package com.foodorder.payment.controller;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.foodorder.common.constant.SecurityConstants;
import com.foodorder.common.result.Result;
import com.foodorder.payment.dto.RefundRecoveryCommand;
import com.foodorder.payment.service.impl.RefundOperationsService;
import com.foodorder.payment.vo.RefundBudgetCheckVO;
import com.foodorder.payment.vo.RefundProtocolVO;
import com.foodorder.payment.vo.RefundRecoveryVO;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

import static com.foodorder.common.security.RequestIdentity.requireAdmin;

@RestController
@RequestMapping("/api/payments/admin/orders/{orderId}/refunds-v2")
public class AdminRefundOperationsController {
    private final RefundOperationsService service;

    public AdminRefundOperationsController(RefundOperationsService service) {
        this.service = service;
    }

    @GetMapping
    public Result<Page<RefundProtocolVO>> list(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long actorId,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false)
                    String role,
            @PathVariable Long orderId,
            @RequestParam(defaultValue = "1") Long current,
            @RequestParam(defaultValue = "10") Long size) {
        requireAdmin(actorId, role);
        return Result.success(service.protocols(orderId, current, size));
    }

    @GetMapping("/budget-check")
    public Result<List<RefundBudgetCheckVO>> check(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long actorId,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false)
                    String role,
            @PathVariable Long orderId) {
        requireAdmin(actorId, role);
        return Result.success(service.check(orderId));
    }

    @PostMapping("/{refundId}/resume")
    public Result<RefundRecoveryVO> resume(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long actorId,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false)
                    String role,
            @PathVariable Long orderId,
            @PathVariable Long refundId,
            @Valid @RequestBody RefundRecoveryCommand command) {
        requireAdmin(actorId, role);
        return Result.success(service.resume(actorId, orderId, refundId, command));
    }
}
