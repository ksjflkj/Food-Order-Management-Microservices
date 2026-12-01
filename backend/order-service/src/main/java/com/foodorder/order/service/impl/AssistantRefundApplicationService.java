package com.foodorder.order.service.impl;

import com.foodorder.common.constant.AssistantBusinessErrorCode;
import com.foodorder.common.constant.RefundReasonCode;
import com.foodorder.common.exception.BusinessException;
import com.foodorder.order.config.OrderProperties;
import com.foodorder.order.dto.AssistantRefundPreviewRequest;
import com.foodorder.order.dto.AssistantRefundSubmitRequest;
import com.foodorder.order.entity.Order;
import com.foodorder.order.mapper.OrderMapper;
import com.foodorder.order.service.OrderService;
import com.foodorder.order.service.RefundReasonPolicy;
import com.foodorder.order.vo.AssistantRefundEligibilityVO;
import com.foodorder.order.vo.AssistantRefundPreviewVO;
import com.foodorder.order.vo.AssistantRefundSubmittedVO;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@Service
public class AssistantRefundApplicationService {
    private static final long PREVIEW_TTL_SECONDS = 300;

    private final OrderMapper orderMapper;
    private final OrderService orderService;
    private final Clock clock;
    private final OrderLifecyclePolicy policy;
    private final AfterSaleGuard afterSales;

    public AssistantRefundApplicationService(
            OrderMapper orderMapper,
            OrderService orderService,
            OrderProperties properties,
            Clock clock
    ) {
        this(orderMapper,orderService,properties,clock,null);
    }
    @org.springframework.beans.factory.annotation.Autowired
    public AssistantRefundApplicationService(OrderMapper orderMapper,OrderService orderService,OrderProperties properties,Clock clock,AfterSaleGuard afterSales) {
        this.orderMapper = orderMapper;
        this.orderService = orderService;
        this.clock = clock == null ? Clock.systemDefaultZone() : clock;
        this.policy = new OrderLifecyclePolicy(properties, this.clock);
        this.afterSales=afterSales;
    }

    public AssistantRefundEligibilityVO eligibility(Long userId, Long orderId) {
        return toEligibility(requireUserOrder(userId, orderId));
    }

    public AssistantRefundPreviewVO preview(
            Long userId,
            Long orderId,
            AssistantRefundPreviewRequest request
    ) {
        return prepare(requireUserOrder(userId, orderId), request);
    }

    public AssistantRefundSubmittedVO submit(
            Long userId,
            Long orderId,
            AssistantRefundSubmitRequest request
    ) {
        Order order = requireUserOrder(userId, orderId);
        if (request.getActionId().equals(order.getRefundRequestNo())) {
            return toSubmitted(order);
        }

        AssistantRefundPreviewVO preview = prepare(order, request);
        if (!preview.previewVersion().equals(request.getPreviewVersion())) {
            throw assistantError(
                    AssistantBusinessErrorCode.REFUND_PREVIEW_STALE,
                    "订单状态、退款资格或退款原因已变化，请重新预览并确认"
            );
        }
        orderService.applyAssistantRefund(
                userId,
                orderId,
                request.getReasonCode(),
                request.getDetails(),
                request.getActionId()
        );
        return toSubmitted(requireUserOrder(userId, orderId));
    }

    private AssistantRefundPreviewVO prepare(Order order, AssistantRefundPreviewRequest request) {
        ensureCanApply(order);
        String refundMode = policy.refundMode(order);
        String details = normalizeDetails(request.getDetails());
        String reason = RefundReasonPolicy.resolve(refundMode, request.getReasonCode(), details);
        LocalDateTime deadline = applicationDeadline(order, refundMode);
        String previewVersion = previewVersion(order, refundMode, request.getReasonCode(), details, deadline);
        return new AssistantRefundPreviewVO(
                previewVersion,
                clock.instant().plusSeconds(PREVIEW_TTL_SECONDS),
                order.getId(),
                order.getOrderNo(),
                order.getMerchantId(),
                order.getMerchantName(),
                order.getTotalAmount(),
                policy.fulfillmentStatus(order),
                policy.refundStatus(order),
                refundMode,
                request.getReasonCode().name(),
                request.getReasonCode().getLabel(),
                details.isBlank() ? null : details,
                reason,
                deadline,
                processMessage(order),
                orderPath(order)
        );
    }

    private AssistantRefundEligibilityVO toEligibility(Order order) {
        String refundMode = policy.refundMode(order);
        boolean independent=afterSales!=null && afterSales.eligibility(order.getId(),false).enrolled();
        boolean canApply = !independent && policy.canApplyRefund(order);
        List<AssistantRefundEligibilityVO.ReasonOption> reasons = canApply
                ? RefundReasonPolicy.allowedReasons(refundMode).stream()
                .map(reason -> new AssistantRefundEligibilityVO.ReasonOption(
                        reason.name(), reason.getLabel(), reason.isDetailsRequired()
                ))
                .toList()
                : List.of();
        return new AssistantRefundEligibilityVO(
                order.getId(),
                order.getOrderNo(),
                order.getMerchantId(),
                order.getMerchantName(),
                order.getTotalAmount(),
                policy.fulfillmentStatus(order),
                policy.refundStatus(order),
                independent ? "INDEPENDENT_AFTER_SALE" : refundMode,
                canApply,
                !independent && policy.canEscalate(order),
                applicationDeadline(order, refundMode),
                order.getRefundReason(),
                order.getRefundRejectReason(),
                independent ? "该订单使用独立售后，请查询原商品剩余数量并确认售后方案" : processMessage(order),
                orderPath(order),
                clock.instant(),
                reasons
        );
    }

    private AssistantRefundSubmittedVO toSubmitted(Order order) {
        return new AssistantRefundSubmittedVO(
                order.getId(),
                order.getOrderNo(),
                policy.refundStatus(order),
                policy.refundMode(order),
                processMessage(order),
                orderPath(order),
                order.getRefundTime() == null
                        ? clock.instant()
                        : order.getRefundTime().atZone(clock.getZone()).toInstant()
        );
    }

    private void ensureCanApply(Order order) {
        if (afterSales!=null) afterSales.requireLegacy(order.getId());
        if (policy.canApplyRefund(order)) {
            return;
        }
        String refundStatus = policy.refundStatus(order);
        if (hasText(order.getRefundRequestNo()) || !RefundStatus.NONE.equals(refundStatus)) {
            throw assistantError(
                    AssistantBusinessErrorCode.REFUND_ALREADY_EXISTS,
                    processMessage(order)
            );
        }
        String message = OrderLifecyclePolicy.REFUND_MODE_AUTO_CANCEL.equals(policy.refundMode(order))
                ? "该订单应使用取消订单流程，不能提交退款申请"
                : "当前订单不满足退款申请条件或已超过售后期限";
        throw assistantError(AssistantBusinessErrorCode.REFUND_NOT_ELIGIBLE, message);
    }

    private Order requireUserOrder(Long userId, Long orderId) {
        Order order = orderId == null ? null : orderMapper.selectById(orderId);
        if (order == null || userId == null || !userId.equals(order.getUserId())) {
            throw assistantError(AssistantBusinessErrorCode.ORDER_UNAVAILABLE, "订单不存在或无权查看");
        }
        return order;
    }

    private LocalDateTime applicationDeadline(Order order, String refundMode) {
        return OrderLifecyclePolicy.REFUND_MODE_AFTER_SALES.equals(refundMode)
                ? policy.afterSalesDeadline(order)
                : null;
    }

    private String processMessage(Order order) {
        String refundStatus = policy.refundStatus(order);
        if (RefundStatus.PENDING.equals(refundStatus)) {
            return "退款申请已提交，等待商家审核";
        }
        if (RefundStatus.REJECTED.equals(refundStatus)) {
            return policy.canApplyRefund(order)
                    ? "商家已拒绝，可申请平台介入或在售后期内重新提交申请"
                    : "商家已拒绝，可在订单详情申请平台介入";
        }
        if (RefundStatus.ARBITRATING.equals(refundStatus)) {
            return "平台正在处理退款争议，请在订单详情查看进度";
        }
        if (RefundStatus.PROCESSING.equals(refundStatus)) {
            return "退款已进入资金处理，请在订单详情查看进度";
        }
        if (RefundStatus.REFUNDED.equals(refundStatus)) {
            return "退款流程已完成，请以支付或钱包到账状态为准";
        }
        if (OrderLifecyclePolicy.REFUND_MODE_AUTO_CANCEL.equals(policy.refundMode(order))) {
            return "该订单应使用取消订单流程";
        }
        if (policy.canApplyRefund(order)) {
            return OrderLifecyclePolicy.REFUND_MODE_AFTER_SALES.equals(policy.refundMode(order))
                    ? "可提交售后退款申请，提交后等待商家审核"
                    : "可提交退款申请，提交后等待商家审核";
        }
        return "当前订单不可提交退款申请";
    }

    private String previewVersion(
            Order order,
            String refundMode,
            RefundReasonCode reasonCode,
            String details,
            LocalDateTime deadline
    ) {
        String snapshot = Stream.of(
                        order.getId(),
                        order.getUserId(),
                        order.getOrderNo(),
                        policy.fulfillmentStatus(order),
                        policy.refundStatus(order),
                        order.getRefundRequestNo(),
                        order.getUpdateTime(),
                        refundMode,
                        deadline,
                        reasonCode,
                        details
                )
                .map(Objects::toString)
                .collect(Collectors.joining("\n"));
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(snapshot.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(digest.length * 2);
            for (byte value : digest) {
                hex.append(String.format("%02x", value));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is unavailable", ex);
        }
    }

    private String normalizeDetails(String details) {
        return details == null ? "" : details.trim();
    }

    private String orderPath(Order order) {
        return "/app/orders/" + order.getId();
    }

    private boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private BusinessException assistantError(AssistantBusinessErrorCode code, String message) {
        return new BusinessException(code.getCode(), message);
    }
}
