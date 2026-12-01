package com.foodorder.order.controller;

import com.foodorder.common.exception.BusinessException;
import com.foodorder.common.result.Result;
import com.foodorder.order.service.impl.OrderSettlementReleaseService;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/internal/order")
public class InternalSettlementReleaseController {
    private final OrderSettlementReleaseService service;

    public InternalSettlementReleaseController(OrderSettlementReleaseService service) {
        this.service = service;
    }

    @PostMapping("/{id}/settlement-release-authorization")
    public Result<Boolean> authorize(
            @RequestHeader(value = "X-Internal-Caller", required = false) String caller,
            @PathVariable Long id,
            @RequestParam Long merchantId,
            @RequestParam String ruleVersion) {
        if (!"merchant-service".equals(caller)) throw new BusinessException(403, "仅商家服务可请求结算释放授权");
        if (id == null || id <= 0 || merchantId == null || merchantId <= 0)
            throw new BusinessException(400, "订单或商家身份无效");
        return Result.success(service.authorize(id, merchantId, ruleVersion));
    }
}
