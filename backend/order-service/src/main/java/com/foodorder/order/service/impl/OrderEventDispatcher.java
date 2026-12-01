package com.foodorder.order.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.foodorder.order.config.OrderEventDispatchProperties;
import com.foodorder.order.client.MarketingInternalClient;
import com.foodorder.order.client.MerchantInternalClient;
import com.foodorder.order.client.MerchantSettlementClient;
import com.foodorder.order.client.NotificationInternalClient;
import com.foodorder.order.client.PaymentClient;
import com.foodorder.order.client.ProductInternalClient;
import com.foodorder.order.client.SeckillInternalClient;
import com.foodorder.order.constant.OrderSourceType;
import com.foodorder.order.entity.Order;
import com.foodorder.order.entity.OrderEventOutbox;
import com.foodorder.order.entity.OrderItem;
import com.foodorder.order.mapper.OrderEventOutboxMapper;
import com.foodorder.order.mapper.OrderItemMapper;
import com.foodorder.order.mapper.OrderMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Set;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.LongSupplier;

import static com.foodorder.order.config.OrderSchedulingConfig.EVENT_WORKER_EXECUTOR;

@Service
@Slf4j
public class OrderEventDispatcher {
    private static final int MAX_ERROR_LENGTH = 500;
    // PROCESSING 超过该时长视为“持有者已崩溃”，允许被重新领取；需大于单次派发的最坏耗时（Feign 超时叠加）。
    static final long STALE_PROCESSING_MINUTES = 5L;

    private final OrderEventOutboxMapper orderEventOutboxMapper;
    private final OrderMapper orderMapper;
    private final OrderFulfillmentReader fulfillmentReader;
    private final AfterSaleCompletionCoordinator afterSaleCompletion;
    private final OrderItemMapper orderItemMapper;
    private final OrderRemoteGateway remoteGateway;
    private final long batchDeadlineNanos;
    private final LongSupplier nanoTime;
    private final Executor workerExecutor;

    private static final OrderEventDispatchProperties DEFAULT_PROPERTIES =
            new OrderEventDispatchProperties(Duration.ofSeconds(60));

    public OrderEventDispatcher(
            OrderEventOutboxMapper orderEventOutboxMapper,
            OrderMapper orderMapper,
            OrderItemMapper orderItemMapper,
            ProductInternalClient productInternalClient,
            MerchantInternalClient merchantInternalClient,
            MarketingInternalClient marketingInternalClient,
            PaymentClient paymentClient,
            MerchantSettlementClient merchantSettlementClient,
            NotificationInternalClient notificationInternalClient
    ) {
        this(orderEventOutboxMapper, orderMapper, orderItemMapper, productInternalClient,
                merchantInternalClient, marketingInternalClient, paymentClient,
                merchantSettlementClient, notificationInternalClient, null, DEFAULT_PROPERTIES);
    }

    public OrderEventDispatcher(
            OrderEventOutboxMapper orderEventOutboxMapper,
            OrderMapper orderMapper,
            OrderItemMapper orderItemMapper,
            ProductInternalClient productInternalClient,
            MerchantInternalClient merchantInternalClient,
            MarketingInternalClient marketingInternalClient,
            PaymentClient paymentClient,
            MerchantSettlementClient merchantSettlementClient,
            NotificationInternalClient notificationInternalClient,
            SeckillInternalClient seckillInternalClient,
            OrderEventDispatchProperties dispatchProperties
    ) {
        this(orderEventOutboxMapper, orderMapper, orderItemMapper, productInternalClient,
                merchantInternalClient, marketingInternalClient, paymentClient,
                merchantSettlementClient, notificationInternalClient, seckillInternalClient,
                dispatchProperties, Runnable::run);
    }

    public OrderEventDispatcher(
            OrderEventOutboxMapper orderEventOutboxMapper,
            OrderMapper orderMapper,
            OrderItemMapper orderItemMapper,
            ProductInternalClient productInternalClient,
            MerchantInternalClient merchantInternalClient,
            MarketingInternalClient marketingInternalClient,
            PaymentClient paymentClient,
            MerchantSettlementClient merchantSettlementClient,
            NotificationInternalClient notificationInternalClient,
            SeckillInternalClient seckillInternalClient,
            OrderEventDispatchProperties dispatchProperties,
            @Qualifier(EVENT_WORKER_EXECUTOR) Executor workerExecutor
    ) {
        this(orderEventOutboxMapper, orderMapper, orderItemMapper, productInternalClient, merchantInternalClient, marketingInternalClient, paymentClient, merchantSettlementClient, notificationInternalClient, seckillInternalClient, dispatchProperties, workerExecutor, null);
    }

    public OrderEventDispatcher(
            OrderEventOutboxMapper orderEventOutboxMapper,
            OrderMapper orderMapper,
            OrderItemMapper orderItemMapper,
            ProductInternalClient productInternalClient,
            MerchantInternalClient merchantInternalClient,
            MarketingInternalClient marketingInternalClient,
            PaymentClient paymentClient,
            MerchantSettlementClient merchantSettlementClient,
            NotificationInternalClient notificationInternalClient,
            SeckillInternalClient seckillInternalClient,
            OrderEventDispatchProperties dispatchProperties,
            @Qualifier(EVENT_WORKER_EXECUTOR) Executor workerExecutor
    , OrderFulfillmentReader fulfillmentReader) {
        this(
                orderEventOutboxMapper,
                orderMapper,
                orderItemMapper,
                new OrderRemoteGateway(
                        productInternalClient,
                        merchantInternalClient,
                        marketingInternalClient,
                        paymentClient,
                        merchantSettlementClient,
                        notificationInternalClient,
                        null,
                        seckillInternalClient
                ),
                dispatchProperties.batchDeadline(),
                System::nanoTime,
                workerExecutor, fulfillmentReader
        );
    }

    @Autowired
    public OrderEventDispatcher(OrderEventOutboxMapper orderEventOutboxMapper,OrderMapper orderMapper,
            OrderItemMapper orderItemMapper,ProductInternalClient productInternalClient,MerchantInternalClient merchantInternalClient,
            MarketingInternalClient marketingInternalClient,PaymentClient paymentClient,MerchantSettlementClient merchantSettlementClient,
            NotificationInternalClient notificationInternalClient,SeckillInternalClient seckillInternalClient,
            OrderEventDispatchProperties dispatchProperties,@Qualifier(EVENT_WORKER_EXECUTOR) Executor workerExecutor,
            OrderFulfillmentReader fulfillmentReader,AfterSaleCompletionCoordinator afterSaleCompletion) {
        this(orderEventOutboxMapper,orderMapper,orderItemMapper,new OrderRemoteGateway(productInternalClient,merchantInternalClient,
                marketingInternalClient,paymentClient,merchantSettlementClient,notificationInternalClient,null,seckillInternalClient),
                dispatchProperties.batchDeadline(),System::nanoTime,workerExecutor,fulfillmentReader,afterSaleCompletion);
    }

    OrderEventDispatcher(
            OrderEventOutboxMapper orderEventOutboxMapper,
            OrderMapper orderMapper,
            OrderRemoteGateway remoteGateway
    ) {
        this(orderEventOutboxMapper, orderMapper, null, remoteGateway,
                DEFAULT_PROPERTIES.batchDeadline(), System::nanoTime);
    }

    OrderEventDispatcher(
            OrderEventOutboxMapper orderEventOutboxMapper,
            OrderMapper orderMapper,
            OrderItemMapper orderItemMapper,
            OrderRemoteGateway remoteGateway
    ) {
        this(orderEventOutboxMapper, orderMapper, orderItemMapper, remoteGateway,
                DEFAULT_PROPERTIES.batchDeadline(), System::nanoTime);
    }

    OrderEventDispatcher(
            OrderEventOutboxMapper orderEventOutboxMapper,
            OrderMapper orderMapper,
            OrderRemoteGateway remoteGateway,
            Duration batchDeadline,
            LongSupplier nanoTime
    ) {
        this(orderEventOutboxMapper, orderMapper, null, remoteGateway, batchDeadline, nanoTime);
    }

    OrderEventDispatcher(
            OrderEventOutboxMapper orderEventOutboxMapper,
            OrderMapper orderMapper,
            OrderItemMapper orderItemMapper,
            OrderRemoteGateway remoteGateway,
            Duration batchDeadline,
            LongSupplier nanoTime
    ) {
        this(orderEventOutboxMapper, orderMapper, orderItemMapper, remoteGateway,
                batchDeadline, nanoTime, Runnable::run);
    }

    OrderEventDispatcher(
            OrderEventOutboxMapper orderEventOutboxMapper,
            OrderMapper orderMapper,
            OrderItemMapper orderItemMapper,
            OrderRemoteGateway remoteGateway,
            Duration batchDeadline,
            LongSupplier nanoTime,
            Executor workerExecutor
    ) {
        this(orderEventOutboxMapper, orderMapper, orderItemMapper, remoteGateway, batchDeadline, nanoTime, workerExecutor, null);
    }

    OrderEventDispatcher(OrderEventOutboxMapper orderEventOutboxMapper, OrderMapper orderMapper, OrderItemMapper orderItemMapper,
            OrderRemoteGateway remoteGateway, Duration batchDeadline, LongSupplier nanoTime, Executor workerExecutor, OrderFulfillmentReader fulfillmentReader) {
        this(orderEventOutboxMapper,orderMapper,orderItemMapper,remoteGateway,batchDeadline,nanoTime,workerExecutor,fulfillmentReader,null);
    }

    OrderEventDispatcher(OrderEventOutboxMapper orderEventOutboxMapper, OrderMapper orderMapper, OrderItemMapper orderItemMapper,
            OrderRemoteGateway remoteGateway, Duration batchDeadline, LongSupplier nanoTime, Executor workerExecutor,
            OrderFulfillmentReader fulfillmentReader,AfterSaleCompletionCoordinator afterSaleCompletion) {
        this.fulfillmentReader = fulfillmentReader;
        this.afterSaleCompletion = afterSaleCompletion;
        this.orderEventOutboxMapper = orderEventOutboxMapper;
        this.orderMapper = orderMapper;
        this.orderItemMapper = orderItemMapper;
        this.remoteGateway = remoteGateway;
        Duration effectiveDeadline = Objects.requireNonNull(batchDeadline, "batchDeadline");
        if (effectiveDeadline.isZero() || effectiveDeadline.isNegative()
                || effectiveDeadline.compareTo(Duration.ofMinutes(STALE_PROCESSING_MINUTES)) >= 0) {
            throw new IllegalArgumentException("batchDeadline must be positive and less than 5 minutes");
        }
        this.batchDeadlineNanos = effectiveDeadline.toNanos();
        this.nanoTime = Objects.requireNonNull(nanoTime, "nanoTime");
        this.workerExecutor = Objects.requireNonNull(workerExecutor, "workerExecutor");
    }

    // One coordinator per instance: a later scan must not overtake an in-flight order group.
    public synchronized int dispatchDueEvents(LocalDateTime now, int batchSize) {
        long deadlineNanos = nanoTime.getAsLong() + batchDeadlineNanos;
        if (nanoTime.getAsLong() >= deadlineNanos) {
            log.info("Order event dispatch batch deadline reached before scan");
            return 0;
        }
        LocalDateTime staleBefore = now.minusMinutes(STALE_PROCESSING_MINUTES);
        // 除到期的 PENDING/FAILED 外，还要回收“卡死的 PROCESSING”：进程在 claim 之后崩溃时事件会永久停在
        // PROCESSING，原扫描条件不含该状态 → 结算/积分（ORDER_COMPLETED）等事件永不重投。
        List<OrderEventOutbox> events = orderEventOutboxMapper.selectList(new LambdaQueryWrapper<OrderEventOutbox>()
                .and(outer -> outer
                        .nested(due -> due
                                .in(OrderEventOutbox::getStatus, OrderEventStatus.PENDING, OrderEventStatus.FAILED)
                                .le(OrderEventOutbox::getNextRetryTime, now))
                        .or(stale -> stale
                                .eq(OrderEventOutbox::getStatus, OrderEventStatus.PROCESSING)
                                .lt(OrderEventOutbox::getUpdateTime, staleBefore)))
                .orderByAsc(OrderEventOutbox::getCreateTime)
                .orderByAsc(OrderEventOutbox::getId)
                .last("LIMIT " + Math.min(50, Math.max(1, batchSize))));
        Map<Long, List<OrderEventOutbox>> byOrder = new LinkedHashMap<>();
        for (OrderEventOutbox event : events) {
            byOrder.computeIfAbsent(event.getOrderId(), ignored -> new ArrayList<>()).add(event);
        }
        List<CompletableFuture<Integer>> workers = new ArrayList<>();
        for (List<OrderEventOutbox> orderEvents : byOrder.values()) {
            try {
                // Claim only when a worker starts, never while waiting in the bounded queue.
                workers.add(CompletableFuture.supplyAsync(
                        () -> dispatchOrderEvents(orderEvents, now, deadlineNanos), workerExecutor));
            } catch (RejectedExecutionException ex) {
                log.warn("Order event worker rejected; unclaimed events remain available for retry");
            }
        }
        int successCount = 0;
        for (CompletableFuture<Integer> worker : workers) {
            try {
                successCount += worker.join();
            } catch (CompletionException ex) {
                log.warn("Order event worker failed; remaining events will be retried", ex.getCause());
            }
        }
        return successCount;
    }

    private int dispatchOrderEvents(List<OrderEventOutbox> events, LocalDateTime now, long deadlineNanos) {
        int successCount = 0;
        for (int index = 0; index < events.size(); index++) {
            OrderEventOutbox event = events.get(index);
            if (nanoTime.getAsLong() >= deadlineNanos) {
                log.info("Order event dispatch batch deadline reached, remainingEvents={}",
                        events.size() - index);
                break;
            }
            LocalDateTime claimToken = claimEvent(event, now);
            if (claimToken == null) {
                continue;
            }
            try {
                dispatchEvent(event);
                if (markSuccess(event, claimToken, now)) {
                    successCount++;
                } else {
                    log.info("Order event lease lost before success acknowledgement, eventId={}",
                            event.getEventId());
                }
            } catch (Exception ex) {
                if (!markFailed(event, claimToken, now, ex)) {
                    log.info("Order event lease lost before failure acknowledgement, eventId={}",
                            event.getEventId());
                }
            }
        }
        return successCount;
    }

    /**
     * Claims an event and returns the exact update_time value used as the lease token.
     * The outbox schema stores DATETIME without fractional precision, so normalize the
     * token before both the claim and the subsequent compare-and-set acknowledgements.
     */
    private LocalDateTime claimEvent(OrderEventOutbox event, LocalDateTime now) {
        LocalDateTime claimToken = now.truncatedTo(ChronoUnit.SECONDS);
        OrderEventOutbox update = new OrderEventOutbox();
        update.setId(event.getId());
        update.setStatus(OrderEventStatus.PROCESSING);
        update.setUpdateTime(claimToken);
        LambdaQueryWrapper<OrderEventOutbox> condition = new LambdaQueryWrapper<OrderEventOutbox>()
                .eq(OrderEventOutbox::getId, event.getId())
                .eq(OrderEventOutbox::getStatus, event.getStatus());
        if (OrderEventStatus.PROCESSING.equals(event.getStatus())) {
            // 回收卡死事件时状态前后都是 PROCESSING，仅靠状态无法互斥；再带上读取到的 update_time 形成 CAS，
            // 确保多实例同时扫到同一条时只有一个抢到。
            condition.eq(OrderEventOutbox::getUpdateTime, event.getUpdateTime());
        }
        return orderEventOutboxMapper.update(update, condition) > 0 ? claimToken : null;
    }

    private void dispatchEvent(OrderEventOutbox event) {
        String eventType = event.getEventType();
        Order order = requireOrder(event.getOrderId());
        if (OrderEventType.SECKILL_ORDER_RELEASE_REQUESTED.equals(eventType)) {
            String reason = OrderStatus.REFUNDED.equals(order.getStatus())
                    ? OrderEventType.ORDER_REFUNDED
                    : OrderEventType.ORDER_CANCELLED;
            remoteGateway.releaseSeckillOrder(order, reason);
            return;
        }
        if (OrderEventType.ORDER_PAYMENT_REFUND_REQUESTED.equals(eventType)) {
            remoteGateway.requestPaymentRefund(order,
                    OrderLifecyclePolicy.REFUND_MODE_AFTER_SALES.equals(refundMode(order))
                            ? "订单售后退款" : "订单退款");
            bestEffortNotify(event, () -> remoteGateway.notifyRefundProcessingToUser(order));
            return;
        }
        // 两类事件区别对待：
        // 1) COMPLETED/REFUNDED 混合了结算/积分等【非幂等】副作用，必须先执行；其通知只能 best-effort
        //    （吞异常），否则通知失败会触发整条事件重试，导致重复结算/发积分。
        // 2) 其余为【纯通知】事件，无其他副作用，通知失败时让异常向上抛出 → 事件 markFailed 重试，
        //    直至最终送达（避免因 merchant-service 短暂不可用/版本不一致而永久丢失商家通知）。
        if (OrderEventType.ORDER_COMPLETED.equals(eventType)) {
            // 完成事件可能晚于退款到账事件被领取；此时不得再次结算或发积分。
            if (!OrderStatus.COMPLETED.equals(order.getStatus())
                    && !OrderStatus.RECEIVED.equals(order.getStatus())) {
                return;
            }
            if (afterSaleCompletion != null && afterSaleCompletion.register(order.getId())) {
                bestEffortNotify(event, () -> remoteGateway.notifyOrderCompletedToUser(order));
                return;
            }
            if (!isZeroAmount(order)) {
                remoteGateway.settleMerchantOrder(order);
                remoteGateway.grantOrderReward(order.getUserId(), order.getId(), order.getTotalAmount());
            }
            bestEffortNotify(event, () -> remoteGateway.notifyOrderCompletedToUser(order));
            return;
        }
        if (OrderEventType.ORDER_REFUNDED.equals(eventType)) {
            // 订单先取消、钱包后扣款的竞争分支已经由 ORDER_CANCELLED 完成资源释放；
            // 晚到退款只需要通知，不应再次冲正结算或回补库存/优惠券/积分。
            if (OrderStatus.CANCELLED.equals(order.getStatus())) {
                bestEffortNotify(event, () -> remoteGateway.notifyOrderRefundedToUser(order));
                return;
            }
            if (shouldReverseCompletionEffects(order)) {
                remoteGateway.reverseMerchantSettlement(order);
            }
            // 资源回补必须在事件内执行（而非 afterCommit 同步调用）：下游 restore 均以 orderId 为幂等键，
            // 天然可重试；失败时抛出 → 事件 markFailed 重试，不会像原先那样订单已进终态却永久漏补。
            restoreRefundResources(order);
            bestEffortNotify(event, () -> remoteGateway.notifyOrderRefundedToUser(order));
            return;
        }
        if (Set.of(OrderEventType.ORDER_PREPARATION_STARTED, OrderEventType.ORDER_DISPATCHED, OrderEventType.ORDER_DELIVERED,
                OrderEventType.ORDER_FULFILLMENT_ISSUE, OrderEventType.ORDER_PICKUP_REMINDER).contains(eventType)) {
            remoteGateway.notifyFulfillmentToUser(order, eventType); return;
        }
        if (OrderEventType.ORDER_ACCEPT_REMINDER.equals(eventType)) {
            remoteGateway.notifyOrderAcceptanceReminderToMerchant(order);return;
        }
        if (OrderEventType.ORDER_PAID.equals(eventType)) {
            remoteGateway.notifyOrderPaidToMerchant(order);
            return;
        }
        if (OrderEventType.ORDER_ACCEPTED.equals(eventType)) {
            remoteGateway.notifyOrderAcceptedToUser(order);
            return;
        }
        if (OrderEventType.ORDER_READY_FOR_RECEIPT.equals(eventType)) {
            remoteGateway.notifyOrderReadyToUser(order);
            return;
        }
        if (OrderEventType.ORDER_CANCELLED.equals(eventType)) {
            // 先回补资源再发通知：两者都可安全重试（restore 幂等、通知失败会重投），
            // 但资源回补优先级更高，不能被通知故障挡在后面。
            restoreCancelledResources(order);
            remoteGateway.notifyOrderCancelledToUser(order);
            return;
        }
        if (OrderEventType.ORDER_REFUND_REQUESTED.equals(eventType)) {
            remoteGateway.notifyRefundRequestedToMerchant(order);
            return;
        }
        if (OrderEventType.ORDER_REFUND_REJECTED.equals(eventType)) {
            remoteGateway.notifyRefundRejectedToUser(order);
            return;
        }
        if (OrderEventType.ORDER_ARBITRATION_REQUESTED.equals(eventType)) {
            remoteGateway.notifyArbitrationRequestedToAdmin(order);
            return;
        }
        if (OrderEventType.ORDER_ARBITRATION_RESOLVED.equals(eventType)) {
            remoteGateway.notifyArbitrationResolvedToUser(order);
        }
    }

    // 取消/退款的资源回补：库存、优惠券、积分。三者的下游接口都以 orderId 为幂等键，
    // 因此整体可安全重试——任一步失败即抛出，由 outbox 重试机制在后续轮次补齐，
    // 而不是像原先 afterCommit 同步调用那样「订单已终态、回补永久丢失」。
    private void restoreCancelledResources(Order order) {
        // 秒杀库存由独立的 SECKILL_ORDER_RELEASE_REQUESTED 事件回补，不能再走普通菜品库存/优惠券路径。
        if (!OrderSourceType.SECKILL.equals(order.getSourceType())) {
            remoteGateway.restoreStock(order.getId(), listOrderItems(order.getId()));
            remoteGateway.restoreCoupon(order.getUserId(), order.getId());
        }
    }

    private void restoreRefundResources(Order order) {
        if (shouldRestoreReservedResources(order)
                && !OrderSourceType.SECKILL.equals(order.getSourceType())) {
            remoteGateway.restoreStock(order.getId(), listOrderItems(order.getId()));
            remoteGateway.restoreCoupon(order.getUserId(), order.getId());
        }
        if (shouldReverseCompletionEffects(order)) {
            remoteGateway.deductRefundedOrderPoints(order.getUserId(), order.getId());
        }
    }

    private boolean shouldReverseCompletionEffects(Order order) {
        // PAID 直接取消通过状态 CAS 阻止继续履约，不会产生完成结算或奖励。
        // 其他来源可能在退款被拒后继续履约；历史/矛盾状态也保留下游退款凭证，防止晚到完成事件入账。
        return !isZeroAmount(order) && (!OrderStatus.PAID.equals(order.getRefundOriginStatus())
                || order.getReceivedTime() != null || order.getCompletedTime() != null);
    }

    private boolean isZeroAmount(Order order) {
        return order != null && order.getTotalAmount() != null && order.getTotalAmount().signum() == 0;
    }

    private boolean shouldRestoreReservedResources(Order order) {
        String origin = OrderStatus.RECEIVED.equals(order.getRefundOriginStatus())
                ? OrderStatus.COMPLETED : order.getRefundOriginStatus();
        if (origin == null) {
            origin = order.getReceivedTime() == null ? OrderStatus.ACCEPTED : OrderStatus.COMPLETED;
        }
        return (OrderStatus.PAID.equals(origin) || OrderStatus.ACCEPTED.equals(origin))
                && (!Integer.valueOf(1).equals(order.getFulfillmentVersion()) || "NOT_STARTED".equals(order.getPreparationStatus()));
    }

    private String refundMode(Order order) {
        String origin = order.getRefundOriginStatus();
        if (OrderStatus.RECEIVED.equals(origin) || OrderStatus.COMPLETED.equals(origin)) {
            return OrderLifecyclePolicy.REFUND_MODE_AFTER_SALES;
        }
        return OrderStatus.PAID.equals(origin)
                ? OrderLifecyclePolicy.REFUND_MODE_AUTO_CANCEL
                : OrderLifecyclePolicy.REFUND_MODE_REFUND;
    }

    private List<OrderItem> listOrderItems(Long orderId) {
        if (orderItemMapper == null) {
            return List.of();
        }
        return orderItemMapper.selectList(new LambdaQueryWrapper<OrderItem>()
                .eq(OrderItem::getOrderId, orderId)
                .orderByAsc(OrderItem::getId));
    }

    // 用于 COMPLETED/REFUNDED：结算/积分已成功执行，通知失败不得使事件重试（否则重复结算），仅记日志。
    private void bestEffortNotify(OrderEventOutbox event, Runnable notifyAction) {
        try {
            notifyAction.run();
        } catch (Exception ex) {
            log.warn("Best-effort notification failed, will not retry event, eventId={}, reason={}",
                    event.getEventId(), ex.getMessage());
        }
    }

    private Order requireOrder(Long orderId) {
        Order order = orderMapper.selectById(orderId);
        if (order == null) {
            throw new IllegalStateException("订单不存在: " + orderId);
        }
        if (fulfillmentReader != null) { fulfillmentReader.attach(order); }
        return order;
    }

    private boolean markSuccess(OrderEventOutbox event, LocalDateTime claimToken, LocalDateTime now) {
        // 重试成功必须显式清空旧错误，不能依赖实体更新的 NOT_NULL 字段策略。
        return orderEventOutboxMapper.update(null, new UpdateWrapper<OrderEventOutbox>()
                .set("status", OrderEventStatus.SUCCESS)
                .set("processed_time", now)
                .set("last_error", null)
                .set("update_time", now)
                .eq("id", event.getId())
                .eq("status", OrderEventStatus.PROCESSING)
                .eq("update_time", claimToken)) > 0;
    }

    private boolean markFailed(OrderEventOutbox event, LocalDateTime claimToken, LocalDateTime now, Exception ex) {
        int retryCount = event.getRetryCount() == null ? 1 : event.getRetryCount() + 1;
        OrderEventOutbox update = new OrderEventOutbox();
        update.setId(event.getId());
        update.setStatus(OrderEventStatus.FAILED);
        update.setRetryCount(retryCount);
        update.setLastError(truncate(ex.getMessage()));
        update.setNextRetryTime(now.plusMinutes(Math.min(30, retryCount * 2L)));
        update.setUpdateTime(now);
        return orderEventOutboxMapper.update(update, new LambdaQueryWrapper<OrderEventOutbox>()
                .eq(OrderEventOutbox::getId, event.getId())
                .eq(OrderEventOutbox::getStatus, OrderEventStatus.PROCESSING)
                .eq(OrderEventOutbox::getUpdateTime, claimToken)) > 0;
    }

    private String truncate(String message) {
        if (message == null || message.length() <= MAX_ERROR_LENGTH) {
            return message;
        }
        return message.substring(0, MAX_ERROR_LENGTH);
    }
}
