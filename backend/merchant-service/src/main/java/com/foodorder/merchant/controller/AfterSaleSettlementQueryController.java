package com.foodorder.merchant.controller;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.foodorder.common.constant.SecurityConstants;
import com.foodorder.common.result.Result;
import com.foodorder.merchant.service.impl.MerchantAfterSaleQueryService;
import com.foodorder.merchant.vo.AfterSaleSettlementAdjustmentVO;
import com.foodorder.merchant.vo.AfterSaleSettlementCheckVO;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import static com.foodorder.common.security.RequestIdentity.requireAdmin;

@RestController
public class AfterSaleSettlementQueryController {
    private final MerchantAfterSaleQueryService queries;

    public AfterSaleSettlementQueryController(MerchantAfterSaleQueryService queries) {
        this.queries = queries;
    }

    @GetMapping("/api/merchant/settlement/after-sales/orders/{orderId}")
    public Result<AfterSaleSettlementCheckVO> check(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long actor,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false)
                    String role,
            @RequestParam Long merchantId,
            @PathVariable Long orderId) {
        return Result.success(queries.check(role, actor, merchantId, orderId));
    }

    @GetMapping("/api/merchant/settlement/after-sales/orders/{orderId}/adjustments")
    public Result<Page<AfterSaleSettlementAdjustmentVO>> page(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long actor,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false)
                    String role,
            @RequestParam Long merchantId,
            @PathVariable Long orderId,
            @RequestParam(defaultValue = "1") Long current,
            @RequestParam(defaultValue = "10") Long size) {
        return Result.success(queries.page(role, actor, merchantId, orderId, current, size));
    }

    @GetMapping("/api/admin/merchant/settlement/after-sales/orders/{orderId}")
    public Result<AfterSaleSettlementCheckVO> adminCheck(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long actor,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false)
                    String role,
            @RequestParam Long merchantId,
            @PathVariable Long orderId) {
        requireAdmin(actor, role);
        return Result.success(queries.check(role, actor, merchantId, orderId));
    }

    @GetMapping("/api/admin/merchant/settlement/after-sales/orders/{orderId}/adjustments")
    public Result<Page<AfterSaleSettlementAdjustmentVO>> adminPage(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long actor,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false)
                    String role,
            @RequestParam Long merchantId,
            @PathVariable Long orderId,
            @RequestParam(defaultValue = "1") Long current,
            @RequestParam(defaultValue = "10") Long size) {
        requireAdmin(actor, role);
        return Result.success(queries.page(role, actor, merchantId, orderId, current, size));
    }
}
