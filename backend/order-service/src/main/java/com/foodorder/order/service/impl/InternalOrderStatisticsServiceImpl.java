package com.foodorder.order.service.impl;

import com.foodorder.common.exception.BusinessException;
import com.foodorder.order.dto.OrderDailySalesRowDTO;
import com.foodorder.order.dto.OrderHotDishRowDTO;
import com.foodorder.order.dto.OrderStatisticsAggregateDTO;
import com.foodorder.order.dto.OrderWorkloadAggregateDTO;
import com.foodorder.order.entity.Order;
import com.foodorder.order.mapper.OrderItemMapper;
import com.foodorder.order.mapper.OrderMapper;
import com.foodorder.order.service.InternalOrderStatisticsService;
import com.foodorder.order.vo.InternalOrderAdminStatisticsVO;
import com.foodorder.order.vo.InternalMerchantOrderWorkloadVO;
import com.foodorder.order.vo.InternalOrderMerchantStatisticsVO;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class InternalOrderStatisticsServiceImpl implements InternalOrderStatisticsService {
    // 这两个集合是「哪些状态算成交 / 算流失」的唯一定义，作为参数传进 SQL，
    // 不在 mapper 里重写字面量：两处各改一次就会静默算错。
    private static final Set<String> PAID_STATUSES = Set.of(
            "PAID", "ACCEPTED", "READY_FOR_RECEIPT", "COMPLETED", "RECEIVED", "REFUNDED");
    private static final Set<String> REFUNDED_STATUSES = Set.of("REFUNDED");
    private static final Set<String> HOT_DISH_STATUSES = Set.of(
            "PAID", "ACCEPTED", "READY_FOR_RECEIPT", "COMPLETED", "RECEIVED");
    private static final String STATUS_REFUNDED = "REFUNDED";
    private static final String STATUS_PENDING_ACCEPTANCE = "PAID";
    private static final String STATUS_PREPARING = "ACCEPTED";
    private static final String STATUS_READY = "READY_FOR_RECEIPT";
    private static final String REFUND_STATUS_PENDING = "PENDING";
    private static final String REFUND_STATUS_NONE = "NONE";
    private static final String REFUND_STATUS_REJECTED = "REJECTED";
    private static final int HOT_DISH_LIMIT = 5;
    private static final int MERCHANT_ID_BATCH_SIZE = 100;
    private static final DateTimeFormatter DAY_LABEL_FORMATTER = DateTimeFormatter.ofPattern("MM-dd");

    private final OrderMapper orderMapper;
    private final OrderItemMapper orderItemMapper;

    public InternalOrderStatisticsServiceImpl(OrderMapper orderMapper, OrderItemMapper orderItemMapper) {
        this.orderMapper = orderMapper;
        this.orderItemMapper = orderItemMapper;
    }

    @Override
    public InternalOrderAdminStatisticsVO getAdminStatistics() {
        InternalOrderMerchantStatisticsVO base = calculateOrderStatistics(null);

        InternalOrderAdminStatisticsVO vo = new InternalOrderAdminStatisticsVO();
        vo.setOrderCount(base.getOrderCount());
        vo.setPaidOrderCount(base.getPaidOrderCount());
        vo.setTodayOrderCount(base.getTodayOrderCount());
        vo.setTodayPaidOrderCount(base.getTodayPaidOrderCount());
        vo.setTotalSalesAmount(base.getTotalSalesAmount());
        vo.setRefundAmount(base.getRefundAmount());
        vo.setNetSalesAmount(base.getNetSalesAmount());
        vo.setTodaySalesAmount(base.getTodaySalesAmount());
        vo.setTodayRefundAmount(base.getTodayRefundAmount());
        vo.setOrderConversionRate(base.getOrderConversionRate());
        vo.setRefundRate(base.getRefundRate());
        vo.setDailySales(base.getDailySales());
        return vo;
    }

    @Override
    public InternalOrderMerchantStatisticsVO getMerchantStatistics(List<Long> merchantIds) {
        List<Long> safeMerchantIds = normalizeMerchantIds(merchantIds);
        if (safeMerchantIds.isEmpty()) {
            InternalOrderMerchantStatisticsVO empty = new InternalOrderMerchantStatisticsVO();
            empty.setDailySales(emptyDailySales());
            return empty;
        }

        InternalOrderMerchantStatisticsVO vo = calculateOrderStatistics(safeMerchantIds);
        vo.setHotDishes(calculateHotDishes(safeMerchantIds));
        return vo;
    }

    @Override
    public InternalMerchantOrderWorkloadVO getMerchantOrderWorkload(List<Long> merchantIds, Integer limit) {
        List<Long> safeMerchantIds = normalizeMerchantIds(merchantIds);
        InternalMerchantOrderWorkloadVO workload = new InternalMerchantOrderWorkloadVO();
        if (safeMerchantIds.isEmpty()) {
            return workload;
        }
        int safeLimit = Math.max(1, Math.min(limit == null ? 10 : limit, 10));
        LocalDate today = LocalDate.now();
        OrderWorkloadAggregateDTO aggregate = aggregateMerchantWorkload(safeMerchantIds, today);
        workload.setTodayOrderCount(aggregate.getTodayOrderCount());
        workload.setPendingAcceptanceCount(aggregate.getPendingAcceptanceCount());
        workload.setPreparingCount(aggregate.getPreparingCount());
        workload.setReadyCount(aggregate.getReadyCount());
        workload.setRefundReviewCount(aggregate.getRefundReviewCount());
        workload.setAttentionOrders(selectMerchantAttentionOrders(safeMerchantIds, safeLimit).stream()
                .map(this::toAttentionOrder)
                .toList());
        return workload;
    }

    /**
     * @param merchantIds null 表示平台全量（管理端），非空表示限定这些商家
     */
    private InternalOrderMerchantStatisticsVO calculateOrderStatistics(List<Long> merchantIds) {
        LocalDate today = LocalDate.now();
        OrderStatisticsAggregateDTO safe = aggregateStatistics(merchantIds, today);

        BigDecimal totalSalesAmount = nullToZero(safe.getTotalSalesAmount());
        BigDecimal refundAmount = nullToZero(safe.getRefundAmount());
        long orderCount = safeCount(safe.getOrderCount());
        long paidOrderCount = safeCount(safe.getPaidOrderCount());

        InternalOrderMerchantStatisticsVO vo = new InternalOrderMerchantStatisticsVO();
        vo.setOrderCount(orderCount);
        vo.setPaidOrderCount(paidOrderCount);
        vo.setTodayOrderCount(safeCount(safe.getTodayOrderCount()));
        vo.setTodayPaidOrderCount(safeCount(safe.getTodayPaidOrderCount()));
        vo.setTotalSalesAmount(totalSalesAmount);
        vo.setRefundAmount(refundAmount);
        vo.setNetSalesAmount(totalSalesAmount.subtract(refundAmount));
        vo.setTodaySalesAmount(nullToZero(safe.getTodaySalesAmount()));
        vo.setTodayRefundAmount(nullToZero(safe.getTodayRefundAmount()));
        vo.setAverageOrderAmount(averageAmount(totalSalesAmount, paidOrderCount));
        vo.setOrderConversionRate(rate(paidOrderCount, orderCount));
        vo.setRefundRate(rate(safeCount(safe.getRefundedOrderCount()), orderCount));
        vo.setDailySales(calculateDailySales(merchantIds, today));
        return vo;
    }

    private OrderStatisticsAggregateDTO aggregateStatistics(List<Long> merchantIds, LocalDate today) {
        if (merchantIds == null) {
            OrderStatisticsAggregateDTO aggregate = orderMapper.aggregateStatistics(
                    null,
                    PAID_STATUSES,
                    REFUNDED_STATUSES,
                    STATUS_REFUNDED,
                    today.atStartOfDay(),
                    today.plusDays(1).atStartOfDay());
            return aggregate == null ? new OrderStatisticsAggregateDTO() : aggregate;
        }

        OrderStatisticsAggregateDTO total = new OrderStatisticsAggregateDTO();
        for (List<Long> batch : merchantIdBatches(merchantIds)) {
            mergeStatisticsAggregate(total, orderMapper.aggregateStatistics(
                    batch,
                    PAID_STATUSES,
                    REFUNDED_STATUSES,
                    STATUS_REFUNDED,
                    today.atStartOfDay(),
                    today.plusDays(1).atStartOfDay()));
        }
        return total;
    }

    private void mergeStatisticsAggregate(
            OrderStatisticsAggregateDTO total,
            OrderStatisticsAggregateDTO current
    ) {
        if (current == null) {
            return;
        }
        total.setOrderCount(safeCount(total.getOrderCount()) + safeCount(current.getOrderCount()));
        total.setPaidOrderCount(safeCount(total.getPaidOrderCount()) + safeCount(current.getPaidOrderCount()));
        total.setRefundedOrderCount(
                safeCount(total.getRefundedOrderCount()) + safeCount(current.getRefundedOrderCount()));
        total.setTodayOrderCount(safeCount(total.getTodayOrderCount()) + safeCount(current.getTodayOrderCount()));
        total.setTodayPaidOrderCount(
                safeCount(total.getTodayPaidOrderCount()) + safeCount(current.getTodayPaidOrderCount()));
        total.setTotalSalesAmount(
                nullToZero(total.getTotalSalesAmount()).add(nullToZero(current.getTotalSalesAmount())));
        total.setRefundAmount(nullToZero(total.getRefundAmount()).add(nullToZero(current.getRefundAmount())));
        total.setTodaySalesAmount(
                nullToZero(total.getTodaySalesAmount()).add(nullToZero(current.getTodaySalesAmount())));
        total.setTodayRefundAmount(
                nullToZero(total.getTodayRefundAmount()).add(nullToZero(current.getTodayRefundAmount())));
    }

    private OrderWorkloadAggregateDTO aggregateMerchantWorkload(List<Long> merchantIds, LocalDate today) {
        OrderWorkloadAggregateDTO total = new OrderWorkloadAggregateDTO();
        for (List<Long> batch : merchantIdBatches(merchantIds)) {
            OrderWorkloadAggregateDTO current = orderMapper.aggregateMerchantWorkload(
                    batch,
                    today.atStartOfDay(),
                    today.plusDays(1).atStartOfDay(),
                    STATUS_PENDING_ACCEPTANCE,
                    STATUS_PREPARING,
                    STATUS_READY,
                    REFUND_STATUS_PENDING,
                    REFUND_STATUS_NONE,
                    REFUND_STATUS_REJECTED
            );
            if (current == null) {
                continue;
            }
            total.setTodayOrderCount(safeCount(total.getTodayOrderCount()) + safeCount(current.getTodayOrderCount()));
            total.setPendingAcceptanceCount(
                    safeCount(total.getPendingAcceptanceCount()) + safeCount(current.getPendingAcceptanceCount()));
            total.setPreparingCount(safeCount(total.getPreparingCount()) + safeCount(current.getPreparingCount()));
            total.setReadyCount(safeCount(total.getReadyCount()) + safeCount(current.getReadyCount()));
            total.setRefundReviewCount(
                    safeCount(total.getRefundReviewCount()) + safeCount(current.getRefundReviewCount()));
            if (total.getOldestPendingTime() == null
                    || (current.getOldestPendingTime() != null
                    && current.getOldestPendingTime().isBefore(total.getOldestPendingTime()))) {
                total.setOldestPendingTime(current.getOldestPendingTime());
            }
        }
        return total;
    }

    private List<Order> selectMerchantAttentionOrders(List<Long> merchantIds, int limit) {
        List<Order> candidates = new ArrayList<>();
        for (List<Long> batch : merchantIdBatches(merchantIds)) {
            List<Order> batchOrders = orderMapper.selectMerchantAttentionOrders(
                    batch,
                    STATUS_PENDING_ACCEPTANCE,
                    STATUS_PREPARING,
                    STATUS_READY,
                    REFUND_STATUS_PENDING,
                    REFUND_STATUS_NONE,
                    REFUND_STATUS_REJECTED,
                    limit
            );
            if (batchOrders != null) {
                candidates.addAll(batchOrders);
            }
        }
        return candidates.stream()
                .filter(order -> order != null)
                .sorted(Comparator
                        .comparingInt(this::attentionOrderPriority)
                        .thenComparing(Order::getCreateTime, Comparator.nullsLast(Comparator.reverseOrder()))
                        .thenComparing(Order::getId, Comparator.nullsLast(Comparator.reverseOrder())))
                .limit(limit)
                .toList();
    }

    private int attentionOrderPriority(Order order) {
        if (REFUND_STATUS_PENDING.equals(order.getRefundStatus())) {
            return 0;
        }
        if (STATUS_PENDING_ACCEPTANCE.equals(order.getStatus())
                && REFUND_STATUS_NONE.equals(order.getRefundStatus())) {
            return 1;
        }
        if (STATUS_PREPARING.equals(order.getStatus())
                && (REFUND_STATUS_NONE.equals(order.getRefundStatus())
                || REFUND_STATUS_REJECTED.equals(order.getRefundStatus()))) {
            return 2;
        }
        if (STATUS_READY.equals(order.getStatus())
                && (REFUND_STATUS_NONE.equals(order.getRefundStatus())
                || REFUND_STATUS_REJECTED.equals(order.getRefundStatus()))) {
            return 3;
        }
        return 4;
    }

    /**
     * 7 天补零仍在 Java：SQL 只回「有成交的那些天」，而前端要的是恒定 7 格的序列。
     * 让数据库生成日历序列（递归 CTE 之类）既不便携也没必要。
     */
    private List<InternalOrderMerchantStatisticsVO.DailySalesVO> calculateDailySales(List<Long> merchantIds, LocalDate today) {
        Map<LocalDate, InternalOrderMerchantStatisticsVO.DailySalesVO> dailyMap = emptyDailySalesMap();
        LocalDate startDate = today.minusDays(6);

        if (merchantIds == null) {
            applyDailySales(dailyMap, orderMapper.selectDailySales(null, PAID_STATUSES, startDate.atStartOfDay()));
        } else {
            for (List<Long> batch : merchantIdBatches(merchantIds)) {
                applyDailySales(dailyMap,
                        orderMapper.selectDailySales(batch, PAID_STATUSES, startDate.atStartOfDay()));
            }
        }

        return new ArrayList<>(dailyMap.values());
    }

    private void applyDailySales(
            Map<LocalDate, InternalOrderMerchantStatisticsVO.DailySalesVO> dailyMap,
            List<OrderDailySalesRowDTO> rows
    ) {
        if (rows == null) {
            return;
        }
        for (OrderDailySalesRowDTO row : rows) {
            if (row == null || row.getSalesDate() == null) {
                continue;
            }
            InternalOrderMerchantStatisticsVO.DailySalesVO daily = dailyMap.get(row.getSalesDate());
            if (daily == null) {
                continue;
            }
            daily.setOrderCount(safeCount(daily.getOrderCount()) + safeCount(row.getOrderCount()));
            daily.setTotalAmount(daily.getTotalAmount().add(nullToZero(row.getTotalAmount())));
        }
    }

    private List<InternalOrderMerchantStatisticsVO.HotDishVO> calculateHotDishes(List<Long> merchantIds) {
        Map<Long, OrderHotDishRowDTO> rowsByDishId = new LinkedHashMap<>();
        for (List<Long> batch : merchantIdBatches(merchantIds)) {
            List<OrderHotDishRowDTO> rows = orderItemMapper.selectHotDishes(
                    batch, HOT_DISH_STATUSES, HOT_DISH_LIMIT);
            if (rows == null) {
                continue;
            }
            for (OrderHotDishRowDTO row : rows) {
                if (row == null || row.getDishId() == null) {
                    continue;
                }
                rowsByDishId.merge(row.getDishId(), row, this::mergeHotDishRow);
            }
        }
        return rowsByDishId.values().stream()
                .sorted(Comparator
                        .comparingInt((OrderHotDishRowDTO row) -> safeCount(row.getSalesCount()))
                        .reversed()
                        .thenComparing(OrderHotDishRowDTO::getDishId))
                .limit(HOT_DISH_LIMIT)
                .map(row -> {
                    InternalOrderMerchantStatisticsVO.HotDishVO dish = newHotDish(row.getDishId());
                    dish.setDishName(row.getDishName());
                    dish.setSalesCount(row.getSalesCount() == null ? 0 : row.getSalesCount());
                    return dish;
                })
                .toList();
    }

    private OrderHotDishRowDTO mergeHotDishRow(OrderHotDishRowDTO left, OrderHotDishRowDTO right) {
        left.setSalesCount(safeCount(left.getSalesCount()) + safeCount(right.getSalesCount()));
        if (left.getDishName() == null
                || (right.getDishName() != null && right.getDishName().compareTo(left.getDishName()) > 0)) {
            left.setDishName(right.getDishName());
        }
        return left;
    }

    private InternalMerchantOrderWorkloadVO.AttentionOrderVO toAttentionOrder(Order order) {
        InternalMerchantOrderWorkloadVO.AttentionOrderVO item = new InternalMerchantOrderWorkloadVO.AttentionOrderVO();
        item.setId(order.getId());
        item.setOrderNo(order.getOrderNo());
        item.setTotalAmount(order.getTotalAmount());
        item.setStatus(order.getStatus());
        item.setRefundStatus(order.getRefundStatus());
        item.setCreateTime(order.getCreateTime());
        return item;
    }

    private Map<LocalDate, InternalOrderMerchantStatisticsVO.DailySalesVO> emptyDailySalesMap() {
        LocalDate today = LocalDate.now();
        Map<LocalDate, InternalOrderMerchantStatisticsVO.DailySalesVO> dailyMap = new LinkedHashMap<>();
        for (int i = 6; i >= 0; i--) {
            LocalDate date = today.minusDays(i);
            InternalOrderMerchantStatisticsVO.DailySalesVO daily = new InternalOrderMerchantStatisticsVO.DailySalesVO();
            daily.setDate(date.format(DAY_LABEL_FORMATTER));
            dailyMap.put(date, daily);
        }
        return dailyMap;
    }

    private List<InternalOrderMerchantStatisticsVO.DailySalesVO> emptyDailySales() {
        return new ArrayList<>(emptyDailySalesMap().values());
    }

    private List<Long> normalizeMerchantIds(List<Long> merchantIds) {
        if (merchantIds == null) {
            throw new BusinessException(400, "商家ID不能为空");
        }
        LinkedHashSet<Long> uniqueIds = new LinkedHashSet<>();
        for (Long merchantId : merchantIds) {
            if (merchantId == null) {
                throw new BusinessException(400, "商家ID不能为空");
            }
            if (merchantId <= 0) {
                throw new BusinessException(400, "商家ID必须为正数");
            }
            uniqueIds.add(merchantId);
        }
        return List.copyOf(uniqueIds);
    }

    private List<List<Long>> merchantIdBatches(List<Long> merchantIds) {
        List<List<Long>> batches = new ArrayList<>((merchantIds.size() + MERCHANT_ID_BATCH_SIZE - 1)
                / MERCHANT_ID_BATCH_SIZE);
        for (int start = 0; start < merchantIds.size(); start += MERCHANT_ID_BATCH_SIZE) {
            batches.add(merchantIds.subList(start, Math.min(start + MERCHANT_ID_BATCH_SIZE, merchantIds.size())));
        }
        return batches;
    }

    private BigDecimal averageAmount(BigDecimal totalAmount, long count) {
        if (count == 0) {
            return BigDecimal.ZERO;
        }
        return totalAmount.divide(BigDecimal.valueOf(count), 2, RoundingMode.HALF_UP);
    }

    private long safeCount(Long value) {
        return value == null ? 0L : value;
    }

    private int safeCount(Integer value) {
        return value == null ? 0 : value;
    }

    private BigDecimal rate(long numerator, long denominator) {
        if (denominator == 0) {
            return BigDecimal.ZERO;
        }
        return BigDecimal.valueOf(numerator)
                .multiply(BigDecimal.valueOf(100))
                .divide(BigDecimal.valueOf(denominator), 2, RoundingMode.HALF_UP);
    }

    private InternalOrderMerchantStatisticsVO.HotDishVO newHotDish(Long dishId) {
        InternalOrderMerchantStatisticsVO.HotDishVO dish = new InternalOrderMerchantStatisticsVO.HotDishVO();
        dish.setDishId(dishId);
        return dish;
    }

    private BigDecimal nullToZero(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }
}
