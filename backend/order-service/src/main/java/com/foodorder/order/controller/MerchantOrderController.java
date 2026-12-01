package com.foodorder.order.controller;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.foodorder.common.constant.SecurityConstants;
import com.foodorder.common.exception.BusinessException;
import com.foodorder.common.result.Result;
import com.foodorder.order.dto.MerchantOrderQueryDTO;
import com.foodorder.order.dto.RefundRejectDTO;
import com.foodorder.order.service.OrderService;
import com.foodorder.order.vo.MerchantOrderDetailVO;
import com.foodorder.order.vo.MerchantOrderVO;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import static com.foodorder.common.security.RequestIdentity.requireUserId;

@RestController
@RequestMapping("/api/merchant/order")
public class MerchantOrderController {
    private final OrderService orderService;

    public MerchantOrderController(OrderService orderService) {
        this.orderService = orderService;
    }

    /**
     * 商家订单列表。**返回体已从 {@code List} 改为 {@code Page}**（前端需读 {@code data.records}）：
     * 原来无分页参数、无 LIMIT，老店铺的历史订单会全量出库。
     */
    @GetMapping("/list")
    public Result<Page<MerchantOrderVO>> list(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            MerchantOrderQueryDTO query
    ) {
        return Result.success(orderService.pageMerchantOrders(requireUserId(userId), query));
    }

    @GetMapping("/{id}")
    public Result<MerchantOrderDetailVO> detail(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @PathVariable Long id
    ) {
        return Result.success(orderService.getMerchantOrderDetail(requireUserId(userId), id));
    }

    @PostMapping("/{id}/accept")
    public Result<String> accept(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @PathVariable Long id
    ) {
        orderService.acceptOrder(requireUserId(userId), id);
        return Result.successMessage("接单成功");
    }

    @PostMapping("/{id}/complete")
    public Result<String> complete(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @PathVariable Long id
    ) {
        orderService.completeOrder(requireUserId(userId), id);
        return Result.successMessage("已完成出餐，等待用户确认收货");
    }

    @PostMapping("/{id}/ready")
    public Result<String> ready(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @PathVariable Long id
    ) {
        orderService.completeOrder(requireUserId(userId), id);
        return Result.successMessage("已完成出餐，等待用户确认收货");
    }

    @PostMapping("/{id}/agree-refund")
    public Result<String> agreeRefund(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
        @PathVariable Long id
    ) {
        orderService.agreeRefund(requireUserId(userId), id);
        return Result.successMessage("已同意退款，款项将原路退回");
    }

    @PostMapping("/{id}/reject-refund")
    public Result<String> rejectRefund(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @PathVariable Long id,
            @Valid @RequestBody RefundRejectDTO dto
    ) {
        Long currentUserId = requireUserId(userId);
        if (dto == null) {
            throw new BusinessException("拒绝原因不能为空");
        }
        orderService.rejectRefund(currentUserId, id, dto.getRejectReason());
        return Result.successMessage("已拒绝退款申请");
    }

}
