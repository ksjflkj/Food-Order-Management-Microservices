package com.foodorder.marketing.controller;

import com.foodorder.common.result.Result;
import com.foodorder.marketing.service.PointService;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;

@RestController
@RequestMapping("/internal/marketing/points")
public class InternalPointController {
    private final PointService pointService;

    public InternalPointController(PointService pointService) {
        this.pointService = pointService;
    }

    @PostMapping("/order-reward")
    public Result<String> grantOrderReward(
            @RequestParam("userId") Long userId,
            @RequestParam("orderId") Long orderId,
            @RequestParam("paidAmount") BigDecimal paidAmount
    ) {
        pointService.grantOrderReward(userId, orderId, paidAmount);
        return Result.successMessage("订单积分发放成功");
    }

    @PostMapping("/refund-deduct")
    public Result<String> deductRefundedOrderPoints(
            @RequestParam("userId") Long userId,
            @RequestParam("orderId") Long orderId
    ) {
        pointService.deductRefundedOrderPoints(userId, orderId);
        return Result.successMessage("退款积分扣回成功");
    }
}
