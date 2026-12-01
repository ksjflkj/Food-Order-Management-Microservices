package com.foodorder.order.controller;

import com.foodorder.common.exception.BusinessException;
import com.foodorder.common.result.OutcomeStatus;
import com.foodorder.common.result.Result;
import com.foodorder.order.dto.AfterSaleRefundCallbackDTO;
import com.foodorder.order.service.impl.AfterSaleRefundCoordinator;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/internal/order")
public class InternalAfterSaleRefundController {
    private final AfterSaleRefundCoordinator coordinator;

    public InternalAfterSaleRefundController(AfterSaleRefundCoordinator coordinator) {
        this.coordinator = coordinator;
    }

    @GetMapping("/{id}/after-sales/{afterSaleNo}/refund-fact")
    public Result<com.foodorder.order.vo.AfterSaleRefundFactVO> fact(
            @RequestHeader(value = "X-Internal-Caller", required = false) String caller,
            @PathVariable Long id,
            @PathVariable String afterSaleNo,
            @RequestParam Long userId) {
        if (!"payment-service".equals(caller)) throw new BusinessException(403, "仅支付服务可核对售后资金事实");
        return Result.success(coordinator.fact(userId, id, afterSaleNo));
    }

    @PostMapping("/{id}/after-sales/refunded")
    public Result<String> refunded(
            @RequestHeader(value = "X-Internal-Caller", required = false) String caller,
            @PathVariable Long id,
            @RequestParam Long userId,
            @Valid @RequestBody AfterSaleRefundCallbackDTO callback) {
        if (!"payment-service".equals(caller)) throw new BusinessException(403, "仅支付服务可回传售后退款事实");
        coordinator.refunded(userId, id, callback);
        return Result.successMessage("单笔售后退款已确认").withOutcome(OutcomeStatus.SUCCESS);
    }
}
