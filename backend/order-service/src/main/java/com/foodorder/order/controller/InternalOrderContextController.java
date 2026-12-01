package com.foodorder.order.controller;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.foodorder.common.result.Result;
import com.foodorder.common.web.PageSupport;
import com.foodorder.order.dto.AdminOrderQueryDTO;
import com.foodorder.order.service.OrderService;
import com.foodorder.order.vo.AdminOrderDetailVO;
import com.foodorder.order.vo.AdminOrderVO;
import com.foodorder.order.vo.MerchantOrderVO;
import com.foodorder.order.vo.OrderDetailVO;
import com.foodorder.order.vo.OrderListVO;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

import static com.foodorder.common.security.RequestIdentity.requireAdmin;
import static com.foodorder.common.security.RequestIdentity.requireUserId;

@RestController
@RequestMapping("/internal/order/context")
public class InternalOrderContextController {
    private final OrderService orderService;

    public InternalOrderContextController(OrderService orderService) {
        this.orderService = orderService;
    }

    @GetMapping("/user-orders")
    public Result<List<OrderListVO>> userOrders(@RequestParam Long actorId) {
        return Result.success(orderService.pageMyOrders(requireUserId(actorId), 1L, 10L).getRecords());
    }

    @GetMapping("/user-orders/{id}")
    public Result<OrderDetailVO> userOrderDetail(
            @RequestParam Long actorId,
            @PathVariable Long id
    ) {
        return Result.success(orderService.getOrderDetail(requireUserId(actorId), id));
    }

    @GetMapping("/merchant-orders")
    public Result<List<MerchantOrderVO>> merchantOrders(@RequestParam Long actorId) {
        return Result.success(orderService.pageMerchantOrders(
                requireUserId(actorId),
                1L,
                PageSupport.MAX_SIZE
        ).getRecords());
    }

    @GetMapping("/admin-orders")
    public Result<Page<AdminOrderVO>> adminOrders(
            @RequestParam Long actorId,
            @RequestParam String actorRole,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String refundStatus,
            @RequestParam(required = false) Long current,
            @RequestParam(required = false) Long size
    ) {
        requireAdmin(actorId, actorRole);
        AdminOrderQueryDTO query = new AdminOrderQueryDTO();
        query.setStatus(status);
        query.setRefundStatus(refundStatus);
        query.setCurrent(current);
        query.setSize(size);
        return Result.success(orderService.pageAdminOrders(query));
    }

    @GetMapping("/admin-orders/{id}")
    public Result<AdminOrderDetailVO> adminOrderDetail(
            @RequestParam Long actorId,
            @RequestParam String actorRole,
            @PathVariable Long id
    ) {
        requireAdmin(actorId, actorRole);
        return Result.success(orderService.getAdminOrderDetail(id));
    }
}
