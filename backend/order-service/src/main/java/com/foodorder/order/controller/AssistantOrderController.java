package com.foodorder.order.controller;

import com.foodorder.common.result.Result;
import com.foodorder.order.service.CartService;
import com.foodorder.order.service.OrderService;
import com.foodorder.order.vo.AssistantCartItemVO;
import com.foodorder.order.vo.AssistantOrderDetailVO;
import com.foodorder.order.vo.AssistantOrderSummaryVO;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/internal/order/assistant/users/{userId}")
public class AssistantOrderController {
    /** 助手按状态筛选时的扫描窗口上限（PageSupport.MAX_SIZE 为 100，取其内的稳妥值）。 */
    private static final long STATUS_SCAN_SIZE = 50L;

    private final OrderService orderService;
    private final CartService cartService;

    public AssistantOrderController(OrderService orderService, CartService cartService) {
        this.orderService = orderService;
        this.cartService = cartService;
    }

    @GetMapping("/orders")
    public Result<List<AssistantOrderSummaryVO>> orders(
            @PathVariable Long userId,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "5") Integer limit
    ) {
        int safeLimit = safeLimit(limit);
        // 只扫最近一页而不是全部历史：原先调 listMyOrders(userId) 会把该用户的所有订单
        // 全量出库，只为了在内存里筛出 5 条。保持「先按状态筛、再截断」的语义不变，
        // 但把扫描范围压到 STATUS_SCAN_SIZE 条以内。
        // 代价：订单数超过该窗口时，更早的匹配状态订单不会被看到——对助手摘要可接受。
        List<AssistantOrderSummaryVO> orders =
                orderService.pageMyOrders(userId, 1L, STATUS_SCAN_SIZE).getRecords().stream()
                        .filter(order -> status == null || status.isBlank() || status.equalsIgnoreCase(order.getStatus()))
                        .limit(safeLimit)
                        .map(AssistantOrderSummaryVO::from)
                        .toList();
        return Result.success(orders);
    }

    @GetMapping("/orders/{orderId}")
    public Result<AssistantOrderDetailVO> orderDetail(
            @PathVariable Long userId,
            @PathVariable Long orderId
    ) {
        return Result.success(AssistantOrderDetailVO.from(orderService.getOrderDetail(userId, orderId)));
    }

    @GetMapping("/cart")
    public Result<List<AssistantCartItemVO>> cart(@PathVariable Long userId) {
        // The service applies the limit before loading product and merchant
        // snapshots; trimming here alone would still fan out for the full cart.
        List<AssistantCartItemVO> cart = cartService.listAssistantOrderCart(userId).stream()
                .map(AssistantCartItemVO::from)
                .toList();
        return Result.success(cart);
    }

    private static int safeLimit(Integer limit) {
        return limit == null ? 5 : Math.max(1, Math.min(limit, 10));
    }
}
