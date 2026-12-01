package com.foodorder.order.service.impl;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.foodorder.order.entity.Order;
import com.foodorder.order.entity.OrderEventOutbox;
import com.foodorder.order.mapper.OrderEventOutboxMapper;
import org.springframework.dao.DuplicateKeyException;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

final class OrderEventPublisher {
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private static final Set<String> REPEATABLE_EVENT_TYPES = Set.of(
            OrderEventType.ORDER_REFUND_REQUESTED,
            OrderEventType.ORDER_REFUND_REJECTED,
            OrderEventType.ORDER_ARBITRATION_REQUESTED,
            OrderEventType.ORDER_ARBITRATION_RESOLVED
    );

    private final OrderEventOutboxMapper orderEventOutboxMapper;
    // 可空：无 trigger 时退化为纯 outbox + 定时轮询（如未装配触发器的旧路径/测试）。
    private final OrderEventDispatchTrigger dispatchTrigger;

    OrderEventPublisher(OrderEventOutboxMapper orderEventOutboxMapper) {
        this(orderEventOutboxMapper, null);
    }

    OrderEventPublisher(OrderEventOutboxMapper orderEventOutboxMapper, OrderEventDispatchTrigger dispatchTrigger) {
        this.orderEventOutboxMapper = orderEventOutboxMapper;
        this.dispatchTrigger = dispatchTrigger;
    }

    void publish(Order order, String eventType) {
        if (orderEventOutboxMapper == null || order == null || order.getId() == null) {
            return;
        }
        String eventId = buildEventId(eventType, order);
        // The outbox DATETIME columns are second-precision. Align the initial due time
        // with that precision so MySQL cannot round it into the next second and make
        // the after-commit dispatcher miss an otherwise immediately runnable event.
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime initialRetryTime = now.truncatedTo(ChronoUnit.SECONDS);
        if (OrderEventType.ORDER_REFUNDED.equals(eventType)
                && (OrderStatus.REFUNDED.equals(order.getStatus())
                    || RefundStatus.REFUNDED.equals(order.getRefundStatus()))) {
            completeRefundRequest(order.getId(), now);
        }
        OrderEventOutbox event = new OrderEventOutbox();
        event.setEventId(eventId);
        event.setOrderId(order.getId());
        event.setOrderNo(order.getOrderNo());
        event.setUserId(order.getUserId());
        event.setMerchantId(order.getMerchantId());
        event.setEventType(eventType);
        event.setPayload(payload(order, eventType));
        event.setStatus(OrderEventStatus.PENDING);
        event.setRetryCount(0);
        event.setNextRetryTime(initialRetryTime);
        event.setCreateTime(now);
        event.setUpdateTime(now);
        try {
            orderEventOutboxMapper.insert(event);
        } catch (DuplicateKeyException ignored) {
            // Another transaction already wrote the same business event.
            return;
        }
        // 事件已入库：请求一次尽快派发。trigger 会在事务提交后异步触发，避免干等定时任务轮询。
        // trigger 为 null（未装配触发能力）时退化为纯 outbox 轮询，行为与改造前一致。
        if (dispatchTrigger != null) {
            dispatchTrigger.requestDispatch();
        }
    }

    private void completeRefundRequest(Long orderId, LocalDateTime now) {
        // The authoritative refund confirmation and its completion event share
        // the caller's order transaction. Once the refund is confirmed, its
        // originating request has succeeded even if that request is in backoff
        // or awaiting a late HTTP reply. Dispatcher acknowledgements require
        // PROCESSING, so a late failure cannot undo this terminal outcome.
        // Preserve retry_count and next_retry_time as the original history.
        orderEventOutboxMapper.update(null, new LambdaUpdateWrapper<OrderEventOutbox>()
                .eq(OrderEventOutbox::getOrderId, orderId)
                .eq(OrderEventOutbox::getEventType, OrderEventType.ORDER_PAYMENT_REFUND_REQUESTED)
                .in(OrderEventOutbox::getStatus, OrderEventStatus.PENDING,
                        OrderEventStatus.FAILED, OrderEventStatus.PROCESSING)
                .set(OrderEventOutbox::getStatus, OrderEventStatus.SUCCESS)
                .set(OrderEventOutbox::getProcessedTime, now)
                .set(OrderEventOutbox::getLastError, null)
                .set(OrderEventOutbox::getUpdateTime, now));
    }

    /**
     * 可重复事件的区分位取「本次状态迁移的时间戳」，而非此前的 selectCount+1。
     *
     * <p>计数方案在并发下会算出同一个序号：两个请求各自读到 count=0、都构造出 {@code ..._1}，
     * 后写者被唯一键挡下并当作「重复事件」静默返回 —— 第二次退款申请就此丢失，
     * 商家永远收不到通知。计数本身也不承担去重职责：这四类事件的 publish 都发生在
     * CAS 状态迁移成功之后（见 OrderLifecycleManager），一次真实迁移必然只调用一次 publish。
     *
     * <p>用 updateTime（CAS 写入的迁移时刻）既保证不同迁移必然得到不同 ID，
     * 又保证同一次迁移重放时 ID 不变，仍能被唯一键正确识别为重复。
     */
    private String buildEventId(String eventType, Order order) {
        if (OrderEventType.ORDER_FULFILLMENT_ISSUE.equals(eventType)) {
            return eventType + "_" + order.getId() + "_" + order.getFulfillmentRowVersion();
        }
        if (!REPEATABLE_EVENT_TYPES.contains(eventType)) {
            return eventType + "_" + order.getId();
        }
        LocalDateTime transitionTime = order.getUpdateTime() == null ? LocalDateTime.now() : order.getUpdateTime();
        return eventType + "_" + order.getId() + "_" + transitionTime.toInstant(ZoneOffset.UTC).toEpochMilli();
    }

    private String payload(Order order, String eventType) {
        Map<String, Object> payload = new LinkedHashMap<>();
        if (Integer.valueOf(1).equals(order.getFulfillmentVersion())) {
            payload.put("fulfillmentVersion", 1); payload.put("fulfillmentRowVersion", order.getFulfillmentRowVersion());
            payload.put("preparationStatus", order.getPreparationStatus()); payload.put("deliveryStatus", order.getDeliveryStatus());
        }
        if (Integer.valueOf(2).equals(order.getPricingVersion())) {
            payload.put("schemaVersion", 2);
            payload.put("pricingVersion", 2);
            payload.put("quoteNo", order.getQuoteNo());
        }
        payload.put("eventType", eventType);
        payload.put("orderId", order.getId());
        payload.put("orderNo", order.getOrderNo());
        payload.put("sourceType", order.getSourceType());
        payload.put("sourceNo", order.getSourceNo());
        payload.put("userId", order.getUserId());
        payload.put("merchantId", order.getMerchantId());
        payload.put("status", order.getStatus());
        payload.put("refundStatus", order.getRefundStatus());
        payload.put("refundOriginStatus", order.getRefundOriginStatus());
        payload.put("totalAmount", order.getTotalAmount());
        try {
            return OBJECT_MAPPER.writeValueAsString(payload);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("订单事件序列化失败", e);
        }
    }
}
