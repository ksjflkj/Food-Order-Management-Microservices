package com.foodorder.order.controller;

import com.foodorder.common.constant.SecurityConstants;
import com.foodorder.common.exception.BusinessException;
import com.foodorder.common.result.Result;
import com.foodorder.order.client.MerchantInternalClient;
import com.foodorder.order.client.dto.MerchantContactDTO;
import com.foodorder.order.entity.Order;
import com.foodorder.order.mapper.OrderMapper;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import static com.foodorder.common.security.RequestIdentity.requireUserId;

@RestController
public class OrderMerchantContactController {
    private final OrderMapper orders;
    private final MerchantInternalClient merchants;

    public OrderMerchantContactController(OrderMapper orders, MerchantInternalClient merchants) {
        this.orders = orders;
        this.merchants = merchants;
    }

    @GetMapping("/api/order/{id}/merchant-contact")
    public Result<MerchantContactDTO> contact(
            @PathVariable long id,
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long actor) {
        Order order = owned(id, requireUserId(actor));
        Result<MerchantContactDTO> result = merchants.contact(order.getMerchantId());
        if (result == null || result.getCode() != 200 || result.getData() == null)
            throw new BusinessException(503, "商家联系信息暂不可用");
        return Result.success(result.getData());
    }

    @GetMapping("/internal/order/{id}/chat-context")
    public Result<ChatOrderContext> context(
            @PathVariable long id, @RequestParam long userId, @RequestParam long merchantId) {
        Order order = owned(id, userId);
        if (order.getMerchantId() != merchantId) throw new BusinessException(403, "订单不属于该门店");
        return Result.success(
                new ChatOrderContext(order.getId(), order.getMerchantId(), order.getOrderNo()));
    }

    private Order owned(long id, long actor) {
        Order order = orders.selectById(id);
        if (order == null || order.getUserId() != actor)
            throw new BusinessException(403, "无权访问该订单");
        return order;
    }

    public record ChatOrderContext(Long orderId, Long merchantId, String orderNo) {}
}
