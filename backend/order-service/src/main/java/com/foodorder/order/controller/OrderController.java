package com.foodorder.order.controller;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.foodorder.common.constant.SecurityConstants;
import com.foodorder.common.exception.BusinessException;
import com.foodorder.common.result.OutcomeStatus;
import com.foodorder.common.result.Result;
import com.foodorder.order.dto.OrderCreateDTO;
import com.foodorder.order.dto.RefundApplyDTO;
import com.foodorder.order.service.OrderPaymentApplicationService;
import com.foodorder.order.service.OrderService;
import com.foodorder.order.vo.OrderCreateVO;
import com.foodorder.order.vo.OrderDetailVO;
import com.foodorder.order.vo.OrderListVO;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import static com.foodorder.common.security.RequestIdentity.requireUserId;

@RestController
@RequestMapping("/api/order")
public class OrderController {
    private static final String IDEMPOTENCY_KEY_HEADER = "Idempotency-Key";
    private static final String IDEMPOTENCY_KEY_PATTERN = "[A-Za-z0-9][A-Za-z0-9._:-]{7,49}";

    private final OrderService orderService;
    private final OrderPaymentApplicationService paymentApplicationService;

    public OrderController(
            OrderService orderService,
            OrderPaymentApplicationService paymentApplicationService
    ) {
        this.orderService = orderService;
        this.paymentApplicationService = paymentApplicationService;
    }

    @PostMapping("/create")
    public Result<OrderCreateVO> create(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @RequestHeader(value = IDEMPOTENCY_KEY_HEADER, required = false) String requestNo,
            @Valid @RequestBody OrderCreateDTO dto
    ) {
        return Result.success(orderService.createOrder(
                requireUserId(userId), dto, requireIdempotencyKey(requestNo)
        ));
    }

    @GetMapping("/request-result")
    public Result<OrderCreateVO> requestResult(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @RequestHeader(value = IDEMPOTENCY_KEY_HEADER, required = false) String requestNo
    ) {
        return Result.success(orderService.getOrderCreateResult(
                requireUserId(userId), requireIdempotencyKey(requestNo)
        ));
    }

    /**
     * 我的订单列表。**返回体已从 {@code List} 改为 {@code Page}**（前端需读 {@code data.records}）：
     * 原来无分页参数、无 LIMIT，重度用户的全部历史订单会一次性出库并序列化。
     * 分页参数缺省时由 {@code PageSupport} 兜底（第 1 页、10 条、上限 100）。
     */
    @GetMapping("/my")
    public Result<Page<OrderListVO>> my(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @RequestParam(required = false) Long current,
            @RequestParam(required = false) Long size,
            @RequestParam(required = false) String status
    ) {
        return Result.success(orderService.pageMyOrders(requireUserId(userId), current, size, status));
    }

    @GetMapping("/{id}")
    public Result<OrderDetailVO> detail(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @PathVariable Long id
    ) {
        return Result.success(orderService.getOrderDetail(requireUserId(userId), id));
    }

    @PostMapping("/{id}/cancel")
    public Result<String> cancel(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @PathVariable Long id
    ) {
        orderService.cancelOrder(requireUserId(userId), id);
        return Result.successMessage("订单取消成功，如已支付将原路退款");
    }

    @PostMapping("/{id}/pay")
    public Result<String> pay(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @PathVariable Long id
    ) {
        Long currentUserId = requireUserId(userId);
        paymentApplicationService.pay(currentUserId, id);
        return Result.successMessage("支付成功").withOutcome(OutcomeStatus.SUCCESS);
    }

    @PostMapping("/{id}/confirm")
    public Result<String> confirm(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @PathVariable Long id
    ) {
        orderService.confirmReceived(requireUserId(userId), id);
        return Result.successMessage("确认收货成功");
    }

    @PostMapping("/{id}/refund")
    public Result<String> refund(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @PathVariable Long id,
            @Valid @RequestBody RefundApplyDTO dto
    ) {
        Long currentUserId = requireUserId(userId);
        if (dto == null) {
            throw new BusinessException("退款原因不能为空");
        }
        if (dto.getReasonCode() != null) {
            orderService.applyRefund(currentUserId, id, dto.getReasonCode(), dto.getDetails());
        } else {
            orderService.applyRefund(currentUserId, id, dto.getReason());
        }
        return Result.successMessage("退款申请已提交，请等待商家审核");
    }

    @PostMapping("/{id}/escalate")
    public Result<String> escalate(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @PathVariable Long id
    ) {
        orderService.escalateToArbitration(requireUserId(userId), id);
        return Result.successMessage("已申请平台介入，请耐心等待平台处理");
    }

    private String requireIdempotencyKey(String requestNo) {
        String normalized = requestNo == null ? "" : requestNo.trim();
        if (!normalized.matches(IDEMPOTENCY_KEY_PATTERN)) {
            throw new BusinessException(400, "Idempotency-Key 格式不正确");
        }
        return normalized;
    }
}
