package com.foodorder.order.controller;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.foodorder.common.constant.SecurityConstants;
import com.foodorder.common.result.Result;
import com.foodorder.order.dto.AfterSaleRecoveryCommand;
import com.foodorder.order.service.impl.AfterSaleOperationsService;
import com.foodorder.order.vo.AfterSaleEffectVO;
import com.foodorder.order.vo.AfterSaleRecoveryVO;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import static com.foodorder.common.security.RequestIdentity.requireAdmin;

@RestController
@RequestMapping("/api/admin/order/{orderId}/after-sales/effects")
public class AdminAfterSaleOperationsController {
    private final AfterSaleOperationsService service;

    public AdminAfterSaleOperationsController(AfterSaleOperationsService service) {
        this.service = service;
    }

    @GetMapping
    public Result<Page<AfterSaleEffectVO>> list(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long actorId,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false)
                    String role,
            @PathVariable Long orderId,
            @RequestParam(defaultValue = "1") Long current,
            @RequestParam(defaultValue = "10") Long size) {
        requireAdmin(actorId, role);
        return Result.success(service.effects(orderId, current, size));
    }

    @PostMapping("/{effectId}/resume")
    public Result<AfterSaleRecoveryVO> resume(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long actorId,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false)
                    String role,
            @PathVariable Long orderId,
            @PathVariable Long effectId,
            @Valid @RequestBody AfterSaleRecoveryCommand command) {
        requireAdmin(actorId, role);
        return Result.success(service.resume(actorId, orderId, effectId, command));
    }
}
