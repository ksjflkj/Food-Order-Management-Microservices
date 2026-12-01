package com.foodorder.order.controller;

import com.foodorder.common.exception.BusinessException;
import com.foodorder.common.result.Result;
import com.foodorder.order.dto.AssistantMerchantOrderQueryDTO;
import com.foodorder.order.dto.AssistantMerchantOrderWorkbenchQueryDTO;
import com.foodorder.order.dto.AssistantMerchantSalesTrendQueryDTO;
import com.foodorder.order.service.OrderService;
import com.foodorder.order.vo.AssistantMerchantOrderDetailVO;
import com.foodorder.order.vo.AssistantMerchantOrderSearchVO;
import com.foodorder.order.vo.AssistantMerchantOrderWorkbenchVO;
import com.foodorder.order.vo.AssistantMerchantSalesTrendVO;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/internal/order/assistant/merchants")
public class AssistantMerchantOrderQueryController {
    private final OrderService orderService;

    public AssistantMerchantOrderQueryController(OrderService orderService) {
        this.orderService = orderService;
    }

    @GetMapping("/orders")
    public Result<AssistantMerchantOrderSearchVO> search(
            @RequestParam Long actorId,
            @Valid @ModelAttribute AssistantMerchantOrderQueryDTO query
    ) {
        return Result.success(orderService.searchAssistantMerchantOrders(requireActor(actorId), query));
    }

    @GetMapping("/orders/{orderId}")
    public Result<AssistantMerchantOrderDetailVO> detail(
            @RequestParam Long actorId,
            @PathVariable Long orderId
    ) {
        return Result.success(orderService.getAssistantMerchantOrderDetail(requireActor(actorId), orderId));
    }

    @GetMapping("/workbench")
    public Result<AssistantMerchantOrderWorkbenchVO> workbench(
            @RequestParam Long actorId,
            @Valid @ModelAttribute AssistantMerchantOrderWorkbenchQueryDTO query
    ) {
        return Result.success(orderService.getAssistantMerchantOrderWorkbench(requireActor(actorId), query));
    }

    @GetMapping("/sales-trends")
    public Result<AssistantMerchantSalesTrendVO> salesTrends(
            @RequestParam Long actorId,
            @Valid @ModelAttribute AssistantMerchantSalesTrendQueryDTO query
    ) {
        return Result.success(orderService.getAssistantMerchantSalesTrend(requireActor(actorId), query));
    }

    private Long requireActor(Long actorId) {
        if (actorId == null) {
            throw new BusinessException(401, "用户未登录");
        }
        return actorId;
    }
}
