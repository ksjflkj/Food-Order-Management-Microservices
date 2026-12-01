package com.foodorder.order.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.foodorder.common.constant.AssistantBusinessErrorCode;
import com.foodorder.common.constant.RefundReasonCode;
import com.foodorder.common.exception.BusinessException;
import com.foodorder.order.config.OrderProperties;
import com.foodorder.order.constant.OrderSourceType;
import com.foodorder.order.entity.Order;
import com.foodorder.order.mapper.OrderMapper;
import com.foodorder.order.service.RefundReasonPolicy;
import com.foodorder.order.vo.OrderPaymentSnapshotVO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

@Slf4j
final class OrderLifecycleManager {
    /**
     * 支付通知可能晚于订单履约事件到达。订单已经越过 PAID 后，支付事实已经生效，
     * 重复通知必须幂等成功，否则支付服务会把正常历史订单当成失败通知无限补偿。
     */
    private static final Set<String> PAYMENT_CONFIRMED_STATUSES = Set.of(
            OrderStatus.PAID,
            OrderStatus.ACCEPTED,
            OrderStatus.READY_FOR_RECEIPT,
            OrderStatus.COMPLETED,
            OrderStatus.RECEIVED,
            OrderStatus.REFUND_PENDING,
            OrderStatus.REFUND_REJECTED,
            OrderStatus.REFUND_ARBITRATING,
            OrderStatus.REFUNDED
    );

    private static final String DEFAULT_ARBITRATION_REJECT_NOTE = "平台仲裁驳回退款申请";
    private static final OrderProperties DEFAULT_PROPERTIES =
            new OrderProperties(Duration.ofMinutes(15), Duration.ofMinutes(5));

    private final OrderMapper orderMapper;
    private final OrderQueryAssembler queryAssembler;
    private final OrderRemoteGateway remoteGateway;
    private final OrderEventPublisher eventPublisher;
    private final TransactionTemplate transactionTemplate;
    private final OrderProperties properties;
    private final Clock clock;
    private final OrderLifecyclePolicy policy;
    private final QuotedOrderCreationCoordinator quotedOrders;
    private final OrderFulfillmentReader fulfillmentReader;
    private final OrderFulfillmentCoordinator fulfillment;
    private final AfterSaleGuard afterSaleGuard;

    OrderLifecycleManager(
            OrderMapper orderMapper,
            OrderQueryAssembler queryAssembler,
            OrderRemoteGateway remoteGateway,
            OrderEventPublisher eventPublisher
    ) {
        this(orderMapper, queryAssembler, remoteGateway, eventPublisher, null,
                DEFAULT_PROPERTIES, Clock.systemDefaultZone());
    }

    OrderLifecycleManager(
            OrderMapper orderMapper,
            OrderQueryAssembler queryAssembler,
            OrderRemoteGateway remoteGateway,
            OrderEventPublisher eventPublisher,
            TransactionTemplate transactionTemplate
    ) {
        this(orderMapper, queryAssembler, remoteGateway, eventPublisher, transactionTemplate,
                DEFAULT_PROPERTIES, Clock.systemDefaultZone());
    }

    OrderLifecycleManager(
            OrderMapper orderMapper,
            OrderQueryAssembler queryAssembler,
            OrderRemoteGateway remoteGateway,
            OrderEventPublisher eventPublisher,
            TransactionTemplate transactionTemplate,
            OrderProperties properties,
            Clock clock
    ) {
        this(orderMapper, queryAssembler, remoteGateway, eventPublisher, transactionTemplate, properties, clock, null);
    }

    OrderLifecycleManager(OrderMapper orderMapper, OrderQueryAssembler queryAssembler, OrderRemoteGateway remoteGateway,
                          OrderEventPublisher eventPublisher, TransactionTemplate transactionTemplate,
                          OrderProperties properties, Clock clock, QuotedOrderCreationCoordinator quotedOrders) {
        this(orderMapper, queryAssembler, remoteGateway, eventPublisher, transactionTemplate, properties, clock, quotedOrders, null, null);
    }

    OrderLifecycleManager(OrderMapper orderMapper, OrderQueryAssembler queryAssembler, OrderRemoteGateway remoteGateway,
            OrderEventPublisher eventPublisher, TransactionTemplate transactionTemplate, OrderProperties properties, Clock clock,
            QuotedOrderCreationCoordinator quotedOrders, OrderFulfillmentReader fulfillmentReader, OrderFulfillmentCoordinator fulfillment) {
        this(orderMapper, queryAssembler, remoteGateway, eventPublisher, transactionTemplate,
                properties, clock, quotedOrders, fulfillmentReader, fulfillment, null);
    }

    OrderLifecycleManager(OrderMapper orderMapper, OrderQueryAssembler queryAssembler, OrderRemoteGateway remoteGateway,
            OrderEventPublisher eventPublisher, TransactionTemplate transactionTemplate, OrderProperties properties, Clock clock,
            QuotedOrderCreationCoordinator quotedOrders, OrderFulfillmentReader fulfillmentReader,
            OrderFulfillmentCoordinator fulfillment, AfterSaleGuard afterSaleGuard) {
        this.fulfillmentReader = fulfillmentReader; this.fulfillment = fulfillment;
        this.orderMapper = orderMapper;
        this.queryAssembler = queryAssembler;
        this.remoteGateway = remoteGateway;
        this.eventPublisher = eventPublisher;
        this.transactionTemplate = transactionTemplate;
        this.properties = properties == null ? DEFAULT_PROPERTIES : properties;
        this.clock = clock == null ? Clock.systemDefaultZone() : clock;
        this.policy = new OrderLifecyclePolicy(this.properties, this.clock);
        this.quotedOrders = quotedOrders;
        this.afterSaleGuard = afterSaleGuard;
    }

    void cancelOrder(Long userId, Long id) {
        Order order = requireUserOrder(userId, id, "无权取消该订单");
        if (!policy.canCancel(order)) {
            throw new BusinessException("当前订单状态不可取消");
        }
        if (OrderStatus.PENDING_PAYMENT.equals(policy.fulfillmentStatus(order))) {
            if (!cancelPendingPayment(order)) {
                throw new BusinessException("当前订单状态不可取消");
            }
            return;
        }
        LocalDateTime now = currentTime();
        if (!changeStateIfCurrent(order, order.getStatus(), storedRefundStatus(order),
                order.getStatus(), RefundStatus.PROCESSING, update -> {
                    update.setRefundOriginStatus(OrderStatus.PAID);
                    update.setRefundReason("用户取消已支付订单");
                    update.setRefundTime(now);
                    update.setRefundRejectReason("");
                })) {
            throw new BusinessException("当前订单状态不可取消");
        }
        requestPaymentRefund(order);
    }

    OrderPaymentSnapshotVO getPaymentSnapshot(Long userId, Long id) {
        Order order = queryAssembler.requirePaymentOrder(userId, id);
        requireQuotedPaymentFacts(order);
        // 定价闸门（审查报告三-1）：两阶段下单的事务1提交后订单即对外可见，但活动折扣/券核销
        // 尚未回写；此窗口内放行快照，用户会按折扣前金额建支付单并真实扣款，事后事务2把金额调低，
        // 差额滞留。只拒绝显式 false：秒杀物化路径与存量行的列默认 1（null 同样放行），不受影响。
        if (OrderStatus.PENDING_PAYMENT.equals(order.getStatus())
                && Boolean.FALSE.equals(order.getPricingFinalized())) {
            throw new BusinessException(409, "订单金额确认中，请稍后重试");
        }
        if (OrderStatus.PENDING_PAYMENT.equals(order.getStatus()) && isPaymentExpired(order, currentTime())) {
            if (!cancelPendingPayment(order)) {
                throw new BusinessException("订单支付状态已变更，请重试");
            }
            throw new BusinessException("订单已超过支付时限");
        }
        return queryAssembler.toPaymentSnapshot(order);
    }

    void markPaidByPayment(Long userId, Long id, String payNo) {
        Order order = requireUserOrder(userId, id, "无权支付该订单");
        if (PAYMENT_CONFIRMED_STATUSES.contains(order.getStatus())) {
            return;
        }
        if (!OrderStatus.PENDING_PAYMENT.equals(order.getStatus())) {
            throw new BusinessException("当前订单状态不可支付");
        }
        requireQuotedPaymentFacts(order);
        if (!changeStateIfCurrent(order, OrderStatus.PENDING_PAYMENT, storedRefundStatus(order),
                OrderStatus.PAID, RefundStatus.NONE, null)) {
            // 同步支付入口和异步回调可能同时确认。REPEATABLE READ 下普通查询会复用
            // 旧快照，必须用当前读判断另一事务是否已经确认支付，且不能重复发布事件。
            Order current = orderMapper.selectOne(new LambdaQueryWrapper<Order>()
                    .eq(Order::getId, id).last("FOR UPDATE"));
            if (current != null && userId.equals(current.getUserId())
                    && PAYMENT_CONFIRMED_STATUSES.contains(current.getStatus())) {
                return;
            }
            throw new BusinessException("当前订单状态不可支付");
        }
        publishEvent(order, OrderEventType.ORDER_PAID);
    }

    void markRefundedByPayment(Long userId, Long id, String refundNo) {
        Order order = requireUserOrder(userId, id, "无权操作该订单");
        if (OrderStatus.REFUNDED.equals(order.getStatus())
                || RefundStatus.REFUNDED.equals(policy.refundStatus(order))) {
            return;
        }
        // 钱包扣款已提交但支付确认尚未落库时，订单可能先被取消并保持
        // CANCELLED + NONE。晚到的退款确认只推进退款维度，不能把取消订单改成
        // REFUNDED，也不能再次回补已由 ORDER_CANCELLED 释放的资源。
        boolean cancelledBeforePaymentConfirmation = OrderStatus.CANCELLED.equals(order.getStatus())
                && RefundStatus.NONE.equals(policy.refundStatus(order));
        boolean legacyRefundState = OrderStatus.REFUND_PENDING.equals(order.getStatus())
                || OrderStatus.REFUND_ARBITRATING.equals(order.getStatus());
        if (!RefundStatus.PROCESSING.equals(policy.refundStatus(order))
                && !legacyRefundState
                && !cancelledBeforePaymentConfirmation) {
            throw new BusinessException("当前订单状态不可退款");
        }
        String nextStatus = cancelledBeforePaymentConfirmation ? OrderStatus.CANCELLED : OrderStatus.REFUNDED;
        if (!changeStateIfCurrent(order, order.getStatus(), storedRefundStatus(order),
                nextStatus, RefundStatus.REFUNDED, null)) {
            throw new BusinessException("退款状态已变更，请重试");
        }
        publishEvent(order, OrderEventType.ORDER_REFUNDED);
        if (!cancelledBeforePaymentConfirmation) {
            if (policy.shouldRestoreReservedResources(order)) {
                publishSeckillRelease(order);
            }
            restoreRefundResourcesUnlessEventDriven(order);
        }
    }

    void confirmReceived(Long userId, Long id) {
        Order order = requireUserOrder(userId, id, "无权操作该订单");
        if (Integer.valueOf(1).equals(order.getFulfillmentVersion()) && fulfillment != null) {
            fulfillment.compatibility("USER", userId, id, "CONFIRM"); return;
        }
        if (!policy.canConfirmReceived(order)) {
            throw new BusinessException("当前订单状态不可确认收货");
        }
        LocalDateTime completedTime = currentTime();
        if (!changeStateIfCurrent(order, order.getStatus(), storedRefundStatus(order),
                OrderStatus.COMPLETED, storedRefundStatus(order), update -> {
                    update.setReceivedTime(completedTime);
                    update.setCompletedTime(completedTime);
                })) {
            throw new BusinessException("当前订单状态不可确认收货");
        }
        publishEvent(order, OrderEventType.ORDER_COMPLETED);
    }

    void applyRefund(Long userId, Long id, String reason) {
        Order order = requireUserOrder(userId, id, "无权操作该订单");
        if (!hasText(reason)) {
            throw new BusinessException("退款原因不能为空");
        }
        applyRefund(order, reason.trim(), "manual-" + UUID.randomUUID());
    }

    void applyRefund(Long userId, Long id, RefundReasonCode reasonCode, String details) {
        Order order = requireUserOrder(userId, id, "无权操作该订单");
        String reason = RefundReasonPolicy.resolve(policy.refundMode(order), reasonCode, details);
        applyRefund(order, reason, "manual-" + UUID.randomUUID());
    }

    void applyAssistantRefund(
            Long userId,
            Long id,
            RefundReasonCode reasonCode,
            String details,
            String actionId
    ) {
        if (!hasText(actionId) || actionId.length() > 64) {
            throw assistantError(AssistantBusinessErrorCode.REFUND_REASON_INVALID, "退款请求标识无效");
        }
        Order order = requireAssistantUserOrder(userId, id);
        if (actionId.equals(order.getRefundRequestNo())) {
            return;
        }
        if (!policy.canApplyRefund(order)) {
            throw existingOrNotEligible(order);
        }
        String reason = RefundReasonPolicy.resolve(policy.refundMode(order), reasonCode, details);
        if (applyRefundIfCurrent(order, reason, actionId)) {
            publishEvent(order, OrderEventType.ORDER_REFUND_REQUESTED);
            return;
        }

        Order latest = requireAssistantUserOrder(userId, id);
        if (actionId.equals(latest.getRefundRequestNo())) {
            return;
        }
        throw existingOrNotEligible(latest);
    }

    private void applyRefund(Order order, String reason, String requestNo) {
        if (!policy.canApplyRefund(order)) {
            throw new BusinessException("当前订单状态不支持退款申请或已超过售后期限");
        }
        if (!applyRefundIfCurrent(order, reason, requestNo)) {
            throw new BusinessException("当前订单状态不支持退款申请");
        }
        publishEvent(order, OrderEventType.ORDER_REFUND_REQUESTED);
    }

    private boolean applyRefundIfCurrent(Order order, String reason, String requestNo) {
        if (afterSaleGuard != null) afterSaleGuard.requireLegacy(order.getId());
        String originStatus = policy.fulfillmentStatus(order);
        LocalDateTime refundTime = currentTime();
        return changeStateIfCurrent(order, order.getStatus(), storedRefundStatus(order),
                normalizeLegacyMainStatus(order, originStatus), RefundStatus.PENDING, update -> {
                    update.setRefundOriginStatus(originStatus);
                    update.setRefundReason(reason);
                    update.setRefundRequestNo(requestNo);
                    update.setRefundTime(refundTime);
                    update.setRefundRejectReason("");
                });
    }

    void acceptOrder(Long merchantUserId, Long id) {
        executeMerchantOrderTransaction(merchantUserId, id, order -> {
            if (isNewFulfillment(order)) { fulfillment.compatibility("MERCHANT", merchantUserId, id, "ACCEPT"); return; }
            if (!policy.canAccept(order)
                    || !changeStateIfCurrent(order, order.getStatus(), storedRefundStatus(order),
                    OrderStatus.ACCEPTED, RefundStatus.NONE, null)) {
                throw new BusinessException("当前订单状态不可接单");
            }
            publishEvent(order, OrderEventType.ORDER_ACCEPTED);
        });
    }

    void completeOrder(Long merchantUserId, Long id) {
        executeMerchantOrderTransaction(merchantUserId, id, order -> {
            if (isNewFulfillment(order)) { fulfillment.compatibility("MERCHANT", merchantUserId, id, "READY"); return; }
            if (!policy.canMarkReady(order)) {
                throw new BusinessException("当前订单状态不可完成出餐");
            }
            LocalDateTime readyTime = currentTime();
            if (!changeStateIfCurrent(order, order.getStatus(), storedRefundStatus(order),
                    OrderStatus.READY_FOR_RECEIPT, storedRefundStatus(order),
                    update -> update.setReadyTime(readyTime))) {
                throw new BusinessException("当前订单状态不可完成出餐");
            }
            publishEvent(order, OrderEventType.ORDER_READY_FOR_RECEIPT);
        });
    }

    void agreeRefund(Long merchantUserId, Long id) {
        executeMerchantOrderTransaction(merchantUserId, id, order -> {
            if (!policy.canReviewRefund(order)) {
                throw new BusinessException("当前订单状态不可同意退款");
            }
            approveRefund(order, "商家同意退款", "当前订单状态不可同意退款");
        });
    }

    void rejectRefund(Long merchantUserId, Long id, String rejectReason) {
        executeMerchantOrderTransaction(merchantUserId, id, order -> {
            if (!hasText(rejectReason)) {
                throw new BusinessException("拒绝原因不能为空");
            }
            if (!policy.canReviewRefund(order)
                    || !changeStateIfCurrent(order, order.getStatus(), storedRefundStatus(order),
                    normalizeLegacyMainStatus(order, policy.fulfillmentStatus(order)), RefundStatus.REJECTED,
                    update -> update.setRefundRejectReason(rejectReason.trim()))) {
                throw new BusinessException("当前订单状态不可拒绝退款");
            }
            publishEvent(order, OrderEventType.ORDER_REFUND_REJECTED);
        });
    }

    void escalateToArbitration(Long userId, Long id) {
        Order order = requireUserOrder(userId, id, "无权操作该订单");
        if (!policy.canEscalate(order)
                || !changeStateIfCurrent(order, order.getStatus(), storedRefundStatus(order),
                normalizeLegacyMainStatus(order, policy.fulfillmentStatus(order)), RefundStatus.ARBITRATING, null)) {
            throw new BusinessException("仅商家拒绝退款后方可申请平台介入");
        }
        publishEvent(order, OrderEventType.ORDER_ARBITRATION_REQUESTED);
    }

    void resolveArbitration(Long id, boolean approve, String note) {
        Order order = orderMapper.selectById(id);
        if (order == null) {
            throw new BusinessException("订单不存在");
        }
        if (fulfillmentReader != null) { fulfillmentReader.attach(order); }
        if (!policy.canArbitrate(order)) {
            throw new BusinessException("该订单当前不在仲裁状态");
        }
        if (approve) {
            approveRefund(order, "平台仲裁同意退款", "该订单当前不在仲裁状态");
            return;
        }
        String resolvedNote = hasText(note) ? note.trim() : DEFAULT_ARBITRATION_REJECT_NOTE;
        if (!changeStateIfCurrent(order, order.getStatus(), storedRefundStatus(order),
                normalizeLegacyMainStatus(order, policy.fulfillmentStatus(order)), RefundStatus.REJECTED,
                update -> update.setRefundRejectReason(resolvedNote))) {
            throw new BusinessException("该订单当前不在仲裁状态");
        }
        publishEvent(order, OrderEventType.ORDER_ARBITRATION_RESOLVED);
    }

    int cancelTimeoutPendingOrders(LocalDateTime now) {
        LocalDateTime effectiveNow = now == null ? currentTime() : now;
        LocalDateTime legacyDeadline = effectiveNow.minus(properties.normalPaymentTimeout());
        List<Order> orders = orderMapper.selectList(new LambdaQueryWrapper<Order>()
                .eq(Order::getStatus, OrderStatus.PENDING_PAYMENT)
                .and(refund -> refund.isNull(Order::getRefundStatus)
                        .or().eq(Order::getRefundStatus, RefundStatus.NONE))
                .and(expired -> expired
                        .le(Order::getExpireTime, effectiveNow)
                        .or(legacy -> legacy
                                .isNull(Order::getExpireTime)
                                .le(Order::getCreateTime, legacyDeadline)))
                .orderByAsc(Order::getExpireTime)
                .orderByAsc(Order::getCreateTime)
                .orderByAsc(Order::getId)
                .last("LIMIT " + properties.timeoutBatchSize()));
        int cancelledCount = 0;
        List<Order> cancelledOrders = new ArrayList<>();
        for (Order order : orders) {
            try {
                if (fulfillmentReader != null) { fulfillmentReader.attach(order); }
                Boolean cancelled = executeInTransaction(() -> {
                    if (changeStateIfCurrent(order, OrderStatus.PENDING_PAYMENT, storedRefundStatus(order),
                            OrderStatus.CANCELLED, RefundStatus.NONE, null)) {
                        publishEvent(order, OrderEventType.ORDER_CANCELLED);
                        publishSeckillRelease(order);
                        return true;
                    }
                    return false;
                });
                if (Boolean.TRUE.equals(cancelled)) {
                    cancelledOrders.add(order);
                    cancelledCount++;
                }
            } catch (Exception ex) {
                log.warn("超时关单失败，跳过该单继续处理后续订单，orderId={}, reason={}",
                        order.getId(), ex.getMessage());
            }
        }
        for (Order order : cancelledOrders) {
            try {
                restoreCancelledResourcesUnlessEventDriven(order);
            } catch (Exception ex) {
                log.warn("超时关单资源回补失败，orderId={}, reason={}", order.getId(), ex.getMessage());
            }
        }
        return cancelledCount;
    }

    int autoCompleteReadyOrders(LocalDateTime now) {
        LocalDateTime effectiveNow = now == null ? currentTime() : now;
        LocalDateTime deadline = effectiveNow.minus(properties.readyAutoCompleteTimeout());
        List<Order> orders = orderMapper.selectList(new LambdaQueryWrapper<Order>()
                .eq(Order::getStatus, OrderStatus.READY_FOR_RECEIPT)
                .le(Order::getReadyTime, deadline)
                .apply(fulfillmentReader != null, "NOT EXISTS (SELECT 1 FROM order_fulfillment f WHERE f.order_id = orders.id)")
                .and(refund -> refund.isNull(Order::getRefundStatus)
                        .or().in(Order::getRefundStatus, RefundStatus.NONE, RefundStatus.REJECTED))
                .orderByAsc(Order::getReadyTime)
                .orderByAsc(Order::getId)
                .last("LIMIT " + properties.timeoutBatchSize()));
        int completedCount = 0;
        for (Order order : orders) {
            try {
                Boolean completed = executeInTransaction(() -> {
                    if (!changeStateIfCurrent(order, OrderStatus.READY_FOR_RECEIPT, storedRefundStatus(order),
                            OrderStatus.COMPLETED, storedRefundStatus(order),
                            update -> update.setCompletedTime(effectiveNow))) {
                        return false;
                    }
                    publishEvent(order, OrderEventType.ORDER_COMPLETED);
                    return true;
                });
                if (Boolean.TRUE.equals(completed)) {
                    completedCount++;
                }
            } catch (Exception ex) {
                log.warn("自动确认收货失败，跳过该单继续处理后续订单，orderId={}, reason={}",
                        order.getId(), ex.getMessage());
            }
        }
        return completedCount;
    }

    private void approveRefund(Order order, String reason, String conflictMessage) {
        if (!changeStateIfCurrent(order, order.getStatus(), storedRefundStatus(order),
                normalizeLegacyMainStatus(order, policy.fulfillmentStatus(order)), RefundStatus.PROCESSING, null)) {
            throw new BusinessException(conflictMessage);
        }
        requestPaymentRefund(order);
    }

    private void requestPaymentRefund(Order order) {
        if (eventPublisher != null) {
            publishEvent(order, OrderEventType.ORDER_PAYMENT_REFUND_REQUESTED);
            return;
        }
        if (!remoteGateway.hasPaymentClient()) {
            throw new BusinessException("支付退款服务未配置");
        }
        remoteGateway.requestPaymentRefund(order,
                OrderLifecyclePolicy.REFUND_MODE_AFTER_SALES.equals(policy.refundMode(order))
                        ? "订单售后退款" : "订单退款");
    }

    private boolean cancelPendingPayment(Order order) {
        if (!changeStateIfCurrent(order, OrderStatus.PENDING_PAYMENT, storedRefundStatus(order),
                OrderStatus.CANCELLED, RefundStatus.NONE, null)) {
            return false;
        }
        publishEvent(order, OrderEventType.ORDER_CANCELLED);
        publishSeckillRelease(order);
        restoreCancelledResourcesUnlessEventDriven(order);
        return true;
    }

    private boolean changeStateIfCurrent(
            Order order,
            String expectedStatus,
            String expectedRefundStatus,
            String nextStatus,
            String nextRefundStatus,
            Consumer<Order> extraColumns
    ) {
        Order update = new Order();
        update.setId(order.getId());
        update.setStatus(nextStatus);
        update.setRefundStatus(nextRefundStatus);
        update.setUpdateTime(currentTime());
        if (extraColumns != null) {
            extraColumns.accept(update);
        }
        LambdaQueryWrapper<Order> condition = new LambdaQueryWrapper<Order>()
                .eq(Order::getId, order.getId())
                .eq(Order::getStatus, expectedStatus);
        if (afterSaleGuard != null && afterSaleGuard.enabled() && !RefundStatus.NONE.equals(nextRefundStatus)) {
            // 与新申请的订单锚点锁配合，避免旧预检通过后等待行锁再覆盖独立售后。
            boolean automaticUnstartedRefund = (OrderStatus.PAID.equals(expectedStatus) || OrderStatus.CANCELLED.equals(expectedStatus))
                    && (RefundStatus.PROCESSING.equals(nextRefundStatus) || RefundStatus.REFUNDED.equals(nextRefundStatus));
            // 创建时登记的 C 订单仍允许无售后历史的取消/拒单整单自动退款；已进入 C 申请后禁止旧写入。
            condition.apply(automaticUnstartedRefund
                    ? "NOT EXISTS (SELECT 1 FROM order_after_sale_account a WHERE a.order_id=orders.id AND a.row_version>0)"
                    : "NOT EXISTS (SELECT 1 FROM order_after_sale_account a WHERE a.order_id=orders.id)");
        }
        if (RefundStatus.NONE.equals(RefundStatus.normalize(expectedRefundStatus))) {
            condition.and(refund -> refund.isNull(Order::getRefundStatus)
                    .or().eq(Order::getRefundStatus, RefundStatus.NONE));
        } else {
            condition.eq(Order::getRefundStatus, expectedRefundStatus);
        }
        boolean updated = orderMapper.update(update, condition) > 0;
        if (updated) {
            if (fulfillmentReader != null) { fulfillmentReader.advance(order, update.getUpdateTime()); }
            order.setStatus(nextStatus);
            order.setRefundStatus(nextRefundStatus);
            order.setUpdateTime(update.getUpdateTime());
            if (extraColumns != null) {
                extraColumns.accept(order);
            }
        }
        return updated;
    }

    private Order requireUserOrder(Long userId, Long id, String forbiddenMessage) {
        Order order = orderMapper.selectById(id);
        if (order == null) {
            throw new BusinessException("订单不存在");
        }
        if (!userId.equals(order.getUserId())) {
            throw new BusinessException(forbiddenMessage);
        }
        if (fulfillmentReader != null) { fulfillmentReader.attach(order); }
        return order;
    }

    private Order requireAssistantUserOrder(Long userId, Long id) {
        Order order = orderMapper.selectById(id);
        if (order == null || userId == null || !userId.equals(order.getUserId())) {
            throw assistantError(AssistantBusinessErrorCode.ORDER_UNAVAILABLE, "订单不存在或无权操作");
        }
        if (fulfillmentReader != null) { fulfillmentReader.attach(order); }
        return order;
    }

    private BusinessException existingOrNotEligible(Order order) {
        String refundStatus = policy.refundStatus(order);
        if (hasText(order.getRefundRequestNo()) || !RefundStatus.NONE.equals(refundStatus)) {
            return assistantError(AssistantBusinessErrorCode.REFUND_ALREADY_EXISTS, "该订单已有退款申请，请查看处理进度");
        }
        return assistantError(AssistantBusinessErrorCode.REFUND_NOT_ELIGIBLE, "当前订单不可提交退款申请");
    }

    private BusinessException assistantError(AssistantBusinessErrorCode code, String message) {
        return new BusinessException(code.getCode(), message);
    }

    private <T> T executeInTransaction(java.util.function.Supplier<T> action) {
        if (transactionTemplate != null) {
            return transactionTemplate.execute(status -> action.get());
        }
        return action.get();
    }

    private void executeMerchantOrderTransaction(Long merchantUserId, Long id, Consumer<Order> action) {
        Order authorizedOrder = queryAssembler.requireOperableMerchantOrder(merchantUserId, id);
        executeInTransaction(() -> {
            Order order = queryAssembler.requireAuthorizedMerchantOrder(id, authorizedOrder.getMerchantId());
            if (fulfillmentReader != null) { fulfillmentReader.attach(order); }
            action.accept(order);
            return null;
        });
    }

    private void restoreCancelledResourcesUnlessEventDriven(Order order) {
        if (eventPublisher != null) {
            return;
        }
        restoreStockAndCoupon(order);
    }

    private void restoreRefundResourcesUnlessEventDriven(Order order) {
        if (eventPublisher != null) {
            return;
        }
        if (policy.shouldRestoreReservedResources(order)) {
            restoreStockAndCoupon(order);
        }
        remoteGateway.deductRefundedOrderPoints(order.getUserId(), order.getId());
    }

    private void restoreStockAndCoupon(Order order) {
        if (!isSeckillOrder(order)) {
            remoteGateway.restoreStock(order.getId(), queryAssembler.listOrderItems(order.getId()));
            remoteGateway.restoreCoupon(order.getUserId(), order.getId());
        }
    }

    private void publishEvent(Order order, String eventType) {
        if (eventPublisher != null) {
            eventPublisher.publish(order, eventType);
        }
    }

    private void requireQuotedPaymentFacts(Order order) {
        if (Integer.valueOf(2).equals(order.getPricingVersion())) {
            if (quotedOrders == null) { throw new BusinessException(409, "订单完整费用服务未配置，不能支付"); }
            quotedOrders.requirePaymentFacts(order);
        }
    }

    private void publishSeckillRelease(Order order) {
        if (isSeckillOrder(order)) {
            publishEvent(order, OrderEventType.SECKILL_ORDER_RELEASE_REQUESTED);
        }
    }

    private boolean isSeckillOrder(Order order) {
        return order != null && OrderSourceType.SECKILL.equals(order.getSourceType());
    }

    private String storedRefundStatus(Order order) {
        return RefundStatus.normalize(order.getRefundStatus());
    }

    private String normalizeLegacyMainStatus(Order order, String effectiveStatus) {
        String status = order.getStatus();
        if (OrderStatus.RECEIVED.equals(status)
                || OrderStatus.REFUND_PENDING.equals(status)
                || OrderStatus.REFUND_REJECTED.equals(status)
                || OrderStatus.REFUND_ARBITRATING.equals(status)) {
            return effectiveStatus;
        }
        return status;
    }

    private boolean isNewFulfillment(Order order) {
        if (fulfillmentReader != null) { fulfillmentReader.attach(order); }
        return fulfillment != null && Integer.valueOf(1).equals(order.getFulfillmentVersion());
    }

    private boolean isPaymentExpired(Order order, LocalDateTime now) {
        if (order.getExpireTime() != null) {
            return !order.getExpireTime().isAfter(now);
        }
        return order.getCreateTime() != null
                && !order.getCreateTime().plus(properties.normalPaymentTimeout()).isAfter(now);
    }

    private LocalDateTime currentTime() {
        return LocalDateTime.ofInstant(clock.instant(), clock.getZone());
    }

    private boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}
