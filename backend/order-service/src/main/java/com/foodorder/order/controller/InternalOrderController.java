package com.foodorder.order.controller;

import com.foodorder.common.result.Result;
import com.foodorder.common.result.OutcomeStatus;
import com.foodorder.order.service.InternalOrderStatisticsService;
import com.foodorder.order.service.OrderService;
import com.foodorder.order.vo.InternalOrderAdminStatisticsVO;
import com.foodorder.order.vo.InternalMerchantOrderWorkloadVO;
import com.foodorder.order.vo.InternalOrderMerchantStatisticsVO;
import com.foodorder.order.vo.OrderPaymentSnapshotVO;
import com.foodorder.order.vo.OrderReviewableVO;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/internal/order")
public class InternalOrderController {
    private final OrderService orderService;
    private final InternalOrderStatisticsService internalOrderStatisticsService;

    public InternalOrderController(OrderService orderService, InternalOrderStatisticsService internalOrderStatisticsService) {
        this.orderService = orderService;
        this.internalOrderStatisticsService = internalOrderStatisticsService;
    }

    @GetMapping("/{id}/reviewable")
    public Result<OrderReviewableVO> reviewable(@PathVariable Long id, @RequestParam Long userId) {
        return Result.success(orderService.getReviewableOrder(userId, id));
    }

    @GetMapping("/ids")
    public Result<List<Long>> idsByOrderNo(@RequestParam String orderNo) {
        return Result.success(orderService.listOrderIdsByOrderNo(orderNo));
    }

    @GetMapping("/{id}/payment-snapshot")
    public Result<OrderPaymentSnapshotVO> paymentSnapshot(@PathVariable Long id, @RequestParam Long userId) {
        return Result.success(orderService.getPaymentSnapshot(userId, id));
    }

    @PostMapping("/{id}/paid")
    public Result<String> markPaid(
            @PathVariable Long id,
            @RequestParam Long userId,
            @RequestParam String payNo
    ) {
        orderService.markPaidByPayment(userId, id, payNo);
        return Result.successMessage("订单支付状态已确认").withOutcome(OutcomeStatus.SUCCESS);
    }

    @PostMapping("/{id}/refunded")
    public Result<String> markRefunded(
            @PathVariable Long id,
            @RequestParam Long userId,
            @RequestParam String refundNo
    ) {
        orderService.markRefundedByPayment(userId, id, refundNo);
        return Result.successMessage("订单退款状态已确认").withOutcome(OutcomeStatus.SUCCESS);
    }

    @GetMapping("/admin-statistics")
    public Result<InternalOrderAdminStatisticsVO> adminStatistics() {
        return Result.success(internalOrderStatisticsService.getAdminStatistics());
    }

    @GetMapping("/merchant-statistics")
    public Result<InternalOrderMerchantStatisticsVO> merchantStatistics(
            @RequestParam("merchantIds") List<Long> merchantIds
    ) {
        return Result.success(internalOrderStatisticsService.getMerchantStatistics(merchantIds));
    }

    @PostMapping("/merchant-statistics")
    public Result<InternalOrderMerchantStatisticsVO> merchantStatisticsBatch(@RequestBody List<Long> merchantIds) {
        return Result.success(internalOrderStatisticsService.getMerchantStatistics(merchantIds));
    }

    @GetMapping("/merchant-workload")
    public Result<InternalMerchantOrderWorkloadVO> merchantWorkload(
            @RequestParam("merchantIds") List<Long> merchantIds,
            @RequestParam(value = "limit", defaultValue = "10") Integer limit
    ) {
        return Result.success(internalOrderStatisticsService.getMerchantOrderWorkload(merchantIds, limit));
    }
}
