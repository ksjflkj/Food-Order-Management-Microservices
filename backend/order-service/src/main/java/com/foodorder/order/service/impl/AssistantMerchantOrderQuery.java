package com.foodorder.order.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.foodorder.common.exception.BusinessException;
import com.foodorder.order.dto.AssistantMerchantOrderQueryDTO;
import com.foodorder.order.dto.AssistantMerchantOrderWorkbenchQueryDTO;
import com.foodorder.order.dto.OrderWorkloadAggregateDTO;
import com.foodorder.order.entity.Order;
import com.foodorder.order.entity.OrderItem;
import com.foodorder.order.mapper.OrderItemMapper;
import com.foodorder.order.mapper.OrderMapper;
import com.foodorder.order.vo.AssistantMerchantOrderDetailVO;
import com.foodorder.order.vo.AssistantMerchantOrderSearchVO;
import com.foodorder.order.vo.AssistantMerchantOrderSummaryVO;
import com.foodorder.order.vo.AssistantMerchantOrderWorkbenchVO;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Set;

import static com.foodorder.order.service.impl.AssistantMerchantQueryScope.batches;
import static com.foodorder.order.service.impl.AssistantMerchantQueryScope.normalizeMerchantId;

/** 助手订单检索和待办队列的规则独立于普通分页及经营报表，避免互相改变查询与展示口径。 */
final class AssistantMerchantOrderQuery {
    private static final int ORDER_LIMIT = 10;
    private static final char LIKE_ESCAPE = '!';
    private static final Set<String> ORDER_STATUSES = Set.of(
            OrderStatus.PENDING_PAYMENT, OrderStatus.PAID, OrderStatus.ACCEPTED,
            OrderStatus.READY_FOR_RECEIPT, OrderStatus.COMPLETED, OrderStatus.RECEIVED,
            OrderStatus.CANCELLED, OrderStatus.REFUND_PENDING, OrderStatus.REFUND_REJECTED,
            OrderStatus.REFUND_ARBITRATING, OrderStatus.REFUNDED);
    private static final Set<String> REFUND_STATUSES = Set.of(
            RefundStatus.NONE, RefundStatus.PENDING, RefundStatus.REJECTED,
            RefundStatus.ARBITRATING, RefundStatus.PROCESSING, RefundStatus.REFUNDED);
    private static final Set<String> WORKBENCH_FOCUS = Set.of(
            "ALL", "PENDING_ACCEPTANCE", "PREPARING", "READY", "REFUND_REVIEW");

    private final OrderMapper orderMapper;
    private final OrderItemMapper orderItemMapper;
    private final AssistantMerchantQueryScope scope;
    private final OrderLifecyclePolicy policy;
    private final Clock clock;
    private final OrderFulfillmentReader fulfillmentReader;

    AssistantMerchantOrderQuery(
            OrderMapper orderMapper,
            OrderItemMapper orderItemMapper,
            AssistantMerchantQueryScope scope,
            OrderLifecyclePolicy policy,
            Clock clock
    ) {
        this(orderMapper, orderItemMapper, scope, policy, clock, null);
    }

    AssistantMerchantOrderQuery(OrderMapper orderMapper, OrderItemMapper orderItemMapper, AssistantMerchantQueryScope scope,
            OrderLifecyclePolicy policy, Clock clock, OrderFulfillmentReader fulfillmentReader) {
        this.fulfillmentReader = fulfillmentReader;
        this.orderMapper = orderMapper;
        this.orderItemMapper = orderItemMapper;
        this.scope = scope;
        this.policy = policy;
        this.clock = clock;
    }

    AssistantMerchantOrderSearchVO search(Long merchantUserId, AssistantMerchantOrderQueryDTO query) {
        AssistantMerchantOrderQueryDTO safeQuery = query == null ? new AssistantMerchantOrderQueryDTO() : query;
        Long merchantId = normalizeMerchantId(safeQuery.getMerchantId());
        String status = normalizeFilter(safeQuery.getStatus(), ORDER_STATUSES, "订单状态参数非法");
        String refundStatus = normalizeFilter(safeQuery.getRefundStatus(), REFUND_STATUSES, "退款状态参数非法");
        String keyword = normalizeKeyword(safeQuery.getKeyword());
        LocalDateTime createdFrom = safeQuery.getCreatedFrom();
        LocalDateTime createdTo = safeQuery.getCreatedTo();
        if ((createdFrom == null) != (createdTo == null)) {
            throw new BusinessException("订单查询开始时间和结束时间必须同时提供");
        }
        if (createdFrom != null && createdTo != null && createdFrom.isAfter(createdTo)) {
            throw new BusinessException("订单查询开始时间不能晚于结束时间");
        }
        if (createdFrom != null && createdTo != null
                && Duration.between(createdFrom, createdTo).compareTo(Duration.ofDays(31)) > 0) {
            throw new BusinessException("订单查询时间跨度不能超过31天");
        }
        int limit = normalizeLimit(safeQuery.getLimit());
        List<Long> scopedMerchantIds = scope.resolve(merchantUserId, merchantId);
        if (scopedMerchantIds.isEmpty()) {
            return new AssistantMerchantOrderSearchVO(0L, List.of());
        }

        String keywordPattern = keyword == null ? null : "%" + escapeLike(keyword) + "%";
        List<List<Long>> merchantBatches = batches(scopedMerchantIds);
        long total = 0L;
        for (List<Long> batch : merchantBatches) {
            total += safeCount(orderMapper.countAssistantMerchantOrders(
                    batch, status, refundStatus, keywordPattern, createdFrom, createdTo));
        }
        if (total == 0L) {
            return new AssistantMerchantOrderSearchVO(0L, List.of());
        }

        List<Order> candidates = new ArrayList<>();
        for (List<Long> batch : merchantBatches) {
            List<Order> batchOrders = orderMapper.selectAssistantMerchantOrders(
                    batch, status, refundStatus, keywordPattern, createdFrom, createdTo, limit);
            if (batchOrders != null) {
                candidates.addAll(batchOrders);
            }
        }
        List<AssistantMerchantOrderSummaryVO> items = candidates.stream()
                .filter(Objects::nonNull)
                .sorted(Comparator
                        .comparing(Order::getCreateTime, Comparator.nullsLast(Comparator.reverseOrder()))
                        .thenComparing(Order::getId, Comparator.nullsLast(Comparator.reverseOrder())))
                .limit(limit)
                .map(order -> AssistantMerchantVoMapper.INSTANCE.toSummary(order, policy))
                .toList();
        return new AssistantMerchantOrderSearchVO(total, items);
    }

    AssistantMerchantOrderDetailVO detail(Long merchantUserId, Long id) {
        List<Long> ownedMerchantIds = scope.resolve(merchantUserId, null);
        if (ownedMerchantIds.isEmpty()) {
            throw new BusinessException("订单不存在或无权查看");
        }
        for (List<Long> batch : batches(ownedMerchantIds)) {
            Order order = orderMapper.selectAssistantMerchantOrderDetail(id, batch);
            if (order != null) {
                if (fulfillmentReader != null) { fulfillmentReader.attach(order); }
                List<OrderItem> items = orderItemMapper.selectList(new LambdaQueryWrapper<OrderItem>()
                        .eq(OrderItem::getOrderId, id)
                        .orderByAsc(OrderItem::getId));
                return AssistantMerchantVoMapper.INSTANCE.toDetail(order, items, policy,fulfillmentReader==null
                        ?OrderFulfillmentVoMapper.INSTANCE.summary(order):fulfillmentReader.assistantSummary(order));
            }
        }
        throw new BusinessException("订单不存在或无权查看");
    }

    AssistantMerchantOrderWorkbenchVO workbench(
            Long merchantUserId, AssistantMerchantOrderWorkbenchQueryDTO query
    ) {
        AssistantMerchantOrderWorkbenchQueryDTO safeQuery = query == null
                ? new AssistantMerchantOrderWorkbenchQueryDTO() : query;
        Long merchantId = normalizeMerchantId(safeQuery.getMerchantId());
        String focus = normalizeFilter(safeQuery.getFocus() == null ? "ALL" : safeQuery.getFocus(),
                WORKBENCH_FOCUS, "工作台关注类型参数非法");
        int limit = normalizeLimit(safeQuery.getLimit());
        List<Long> scopedMerchantIds = scope.resolve(merchantUserId, merchantId);
        LocalDateTime queriedAt = LocalDateTime.now(clock);
        if (scopedMerchantIds.isEmpty()) {
            return new AssistantMerchantOrderWorkbenchVO(0, 0, 0, 0, 0, null, List.of(), queriedAt);
        }

        OrderWorkloadAggregateDTO aggregate = aggregateWorkbenchWorkload(scopedMerchantIds, LocalDate.now(clock));
        Long oldestPendingMinutes = aggregate.getOldestPendingTime() == null
                ? null : elapsedMinutes(aggregate.getOldestPendingTime(), queriedAt);
        List<AssistantMerchantOrderWorkbenchVO.Item> items = selectWorkbenchOrders(scopedMerchantIds, focus, limit)
                .stream()
                .map(order -> AssistantMerchantVoMapper.INSTANCE.toWorkbenchItem(
                        order, attentionType(order), elapsedMinutes(order.getCreateTime(), queriedAt), policy))
                .toList();
        return new AssistantMerchantOrderWorkbenchVO(
                safeCount(aggregate.getTodayOrderCount()),
                safeCount(aggregate.getPendingAcceptanceCount()),
                safeCount(aggregate.getPreparingCount()),
                safeCount(aggregate.getReadyCount()),
                safeCount(aggregate.getRefundReviewCount()),
                oldestPendingMinutes,
                items,
                queriedAt);
    }

    private String attentionType(Order order) {
        String refundStatus = policy.refundStatus(order);
        if (RefundStatus.PENDING.equals(refundStatus)) {
            return "REFUND_REVIEW";
        }
        String status = policy.fulfillmentStatus(order);
        if (OrderStatus.PAID.equals(status)) {
            return "PENDING_ACCEPTANCE";
        }
        if (OrderStatus.ACCEPTED.equals(status)) {
            return "PREPARING";
        }
        if (OrderStatus.READY_FOR_RECEIPT.equals(status)) {
            return "READY";
        }
        return "ALL";
    }

    private OrderWorkloadAggregateDTO aggregateWorkbenchWorkload(List<Long> merchantIds, LocalDate today) {
        OrderWorkloadAggregateDTO total = new OrderWorkloadAggregateDTO();
        for (List<Long> batch : batches(merchantIds)) {
            OrderWorkloadAggregateDTO current = orderMapper.aggregateMerchantWorkload(
                    batch,
                    today.atStartOfDay(),
                    today.plusDays(1).atStartOfDay(),
                    OrderStatus.PAID,
                    OrderStatus.ACCEPTED,
                    OrderStatus.READY_FOR_RECEIPT,
                    RefundStatus.PENDING,
                    RefundStatus.NONE,
                    RefundStatus.REJECTED);
            if (current == null) {
                continue;
            }
            total.setTodayOrderCount(safeCount(total.getTodayOrderCount()) + safeCount(current.getTodayOrderCount()));
            total.setPendingAcceptanceCount(
                    safeCount(total.getPendingAcceptanceCount()) + safeCount(current.getPendingAcceptanceCount()));
            total.setPreparingCount(safeCount(total.getPreparingCount()) + safeCount(current.getPreparingCount()));
            total.setReadyCount(safeCount(total.getReadyCount()) + safeCount(current.getReadyCount()));
            total.setRefundReviewCount(safeCount(total.getRefundReviewCount()) + safeCount(current.getRefundReviewCount()));
            if (total.getOldestPendingTime() == null
                    || (current.getOldestPendingTime() != null
                    && current.getOldestPendingTime().isBefore(total.getOldestPendingTime()))) {
                total.setOldestPendingTime(current.getOldestPendingTime());
            }
        }
        return total;
    }

    private List<Order> selectWorkbenchOrders(List<Long> merchantIds, String focus, int limit) {
        List<Order> candidates = new ArrayList<>();
        for (List<Long> batch : batches(merchantIds)) {
            List<Order> batchOrders = orderMapper.selectAssistantMerchantWorkbenchOrders(
                    batch, focus, OrderStatus.PAID, OrderStatus.ACCEPTED, OrderStatus.READY_FOR_RECEIPT,
                    RefundStatus.PENDING, RefundStatus.NONE, RefundStatus.REJECTED, limit);
            if (batchOrders != null) {
                candidates.addAll(batchOrders);
            }
        }
        return candidates.stream()
                .filter(Objects::nonNull)
                .sorted(Comparator.comparingInt(this::attentionOrderPriority)
                        .thenComparing(Order::getCreateTime, Comparator.nullsLast(Comparator.naturalOrder()))
                        .thenComparing(Order::getId, Comparator.nullsLast(Comparator.reverseOrder())))
                .limit(limit)
                .toList();
    }

    private int attentionOrderPriority(Order order) {
        if (RefundStatus.PENDING.equals(order.getRefundStatus())) {
            return 0;
        }
        if (OrderStatus.PAID.equals(order.getStatus()) && RefundStatus.NONE.equals(order.getRefundStatus())) {
            return 1;
        }
        if (OrderStatus.ACCEPTED.equals(order.getStatus())
                && (RefundStatus.NONE.equals(order.getRefundStatus())
                || RefundStatus.REJECTED.equals(order.getRefundStatus()))) {
            return 2;
        }
        if (OrderStatus.READY_FOR_RECEIPT.equals(order.getStatus())
                && (RefundStatus.NONE.equals(order.getRefundStatus())
                || RefundStatus.REJECTED.equals(order.getRefundStatus()))) {
            return 3;
        }
        return 4;
    }

    private long elapsedMinutes(LocalDateTime start, LocalDateTime end) {
        if (start == null || !start.isBefore(end)) {
            return 0L;
        }
        return Duration.between(start, end).toMinutes();
    }

    private String normalizeFilter(String value, Set<String> allowedValues, String errorMessage) {
        if (!hasText(value)) {
            return null;
        }
        String normalized = value.trim().toUpperCase();
        if (!allowedValues.contains(normalized)) {
            throw new BusinessException(errorMessage);
        }
        return normalized;
    }

    private String escapeLike(String value) {
        String escape = String.valueOf(LIKE_ESCAPE);
        return value.replace(escape, escape + escape).replace("%", escape + "%").replace("_", escape + "_");
    }

    private String normalizeKeyword(String value) {
        if (!hasText(value)) {
            return null;
        }
        String normalized = value.trim();
        if (normalized.length() > 64) {
            throw new BusinessException("搜索关键词不能超过64个字符");
        }
        return normalized;
    }

    private int normalizeLimit(Integer limit) {
        int normalized = limit == null ? ORDER_LIMIT : limit;
        if (normalized < 1 || normalized > ORDER_LIMIT) {
            throw new BusinessException("查询数量必须在1到10之间");
        }
        return normalized;
    }

    private long safeCount(Number count) {
        return count == null ? 0L : count.longValue();
    }

    private boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}
