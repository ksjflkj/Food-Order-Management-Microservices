package com.foodorder.order.service.impl;

import com.foodorder.common.exception.BusinessException;
import com.foodorder.order.dto.AssistantMerchantDailySalesRowDTO;
import com.foodorder.order.dto.AssistantMerchantSalesAggregateDTO;
import com.foodorder.order.dto.AssistantMerchantSalesTrendQueryDTO;
import com.foodorder.order.dto.AssistantMerchantTopDishRowDTO;
import com.foodorder.order.mapper.OrderItemMapper;
import com.foodorder.order.mapper.OrderMapper;
import com.foodorder.order.vo.AssistantMerchantSalesTrendVO;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.foodorder.order.service.impl.AssistantMerchantQueryScope.batches;
import static com.foodorder.order.service.impl.AssistantMerchantQueryScope.normalizeMerchantId;

/** 经营统计的时间窗口、退款口径与跨批次聚合集中维护，不参与订单状态迁移。 */
final class AssistantMerchantSalesQuery {
    private static final Set<String> PAID_STATUSES = Set.of(
            OrderStatus.PAID, OrderStatus.ACCEPTED, OrderStatus.READY_FOR_RECEIPT,
            OrderStatus.COMPLETED, OrderStatus.RECEIVED, OrderStatus.REFUNDED);
    private static final Set<String> COMPLETED_STATUSES = Set.of(OrderStatus.COMPLETED, OrderStatus.RECEIVED);
    private static final Set<String> TOP_DISH_STATUSES = Set.of(
            OrderStatus.PAID, OrderStatus.ACCEPTED, OrderStatus.READY_FOR_RECEIPT,
            OrderStatus.COMPLETED, OrderStatus.RECEIVED);

    private final OrderMapper orderMapper;
    private final OrderItemMapper orderItemMapper;
    private final AssistantMerchantQueryScope scope;
    private final Clock clock;

    AssistantMerchantSalesQuery(
            OrderMapper orderMapper, OrderItemMapper orderItemMapper, AssistantMerchantQueryScope scope, Clock clock
    ) {
        this.orderMapper = orderMapper;
        this.orderItemMapper = orderItemMapper;
        this.scope = scope;
        this.clock = clock;
    }

    AssistantMerchantSalesTrendVO trend(Long merchantUserId, AssistantMerchantSalesTrendQueryDTO query) {
        AssistantMerchantSalesTrendQueryDTO safeQuery = query == null ? new AssistantMerchantSalesTrendQueryDTO() : query;
        Long merchantId = normalizeMerchantId(safeQuery.getMerchantId());
        int days = normalizeTrendDays(safeQuery.getDays());
        int topLimit = normalizeTopLimit(safeQuery.getTopLimit());
        boolean comparePrevious = !Boolean.FALSE.equals(safeQuery.getComparePrevious());
        List<Long> scopedMerchantIds = scope.resolve(merchantUserId, merchantId);
        LocalDateTime queriedAt = LocalDateTime.now(clock);
        LocalDate periodEnd = LocalDate.now(clock);
        LocalDate periodStart = periodEnd.minusDays(days - 1L);
        if (scopedMerchantIds.isEmpty()) {
            return emptySalesTrend(days, periodStart, periodEnd, queriedAt);
        }

        LocalDateTime startInclusive = periodStart.atStartOfDay();
        LocalDateTime endExclusive = periodEnd.plusDays(1).atStartOfDay();
        AssistantMerchantSalesAggregateDTO current = aggregateSales(scopedMerchantIds, startInclusive, endExclusive);
        BigDecimal grossSales = nullToZero(current.getGrossSalesAmount());
        BigDecimal refundAmount = nullToZero(current.getRefundAmount());
        BigDecimal netSales = grossSales.subtract(refundAmount);
        long paidOrderCount = safeCount(current.getPaidOrderCount());
        List<AssistantMerchantSalesTrendVO.DailySales> dailySales = buildDailySales(scopedMerchantIds, periodStart, periodEnd);
        List<AssistantMerchantSalesTrendVO.TopDish> topDishes = buildTopDishes(
                scopedMerchantIds, startInclusive, endExclusive, topLimit);
        AssistantMerchantSalesTrendVO.Comparison comparison = comparePrevious
                ? buildSalesComparison(scopedMerchantIds, periodStart, days, current, netSales) : null;
        return new AssistantMerchantSalesTrendVO(
                days, periodStart, periodEnd,
                safeCount(current.getOrderCount()),
                paidOrderCount,
                safeCount(current.getCompletedOrderCount()),
                netSales,
                averageAmount(netSales, paidOrderCount),
                refundAmount,
                safeCount(current.getRefundOrderCount()),
                rate(safeCount(current.getRefundOrderCount()), paidOrderCount),
                dailySales,
                topDishes,
                comparison,
                queriedAt);
    }

    private List<AssistantMerchantSalesTrendVO.DailySales> buildDailySales(
            List<Long> merchantIds, LocalDate periodStart, LocalDate periodEnd
    ) {
        Map<LocalDate, AssistantMerchantSalesTrendVO.DailySales> byDate = new LinkedHashMap<>();
        for (LocalDate date = periodStart; !date.isAfter(periodEnd); date = date.plusDays(1)) {
            byDate.put(date, new AssistantMerchantSalesTrendVO.DailySales(date, 0, BigDecimal.ZERO, BigDecimal.ZERO));
        }
        for (List<Long> batch : batches(merchantIds)) {
            List<AssistantMerchantDailySalesRowDTO> rows = orderMapper.selectAssistantMerchantDailySales(
                    batch, PAID_STATUSES, OrderStatus.REFUNDED,
                    periodStart.atStartOfDay(), periodEnd.plusDays(1).atStartOfDay());
            if (rows == null) {
                continue;
            }
            rows.forEach(row -> {
                if (row == null || row.getSalesDate() == null || !byDate.containsKey(row.getSalesDate())) {
                    return;
                }
                AssistantMerchantSalesTrendVO.DailySales existing = byDate.get(row.getSalesDate());
                BigDecimal gross = nullToZero(row.getGrossSalesAmount());
                BigDecimal refund = nullToZero(row.getRefundAmount());
                byDate.put(row.getSalesDate(), new AssistantMerchantSalesTrendVO.DailySales(
                        row.getSalesDate(),
                        existing.paidOrderCount() + safeCount(row.getPaidOrderCount()),
                        existing.netSalesAmount().add(gross).subtract(refund),
                        existing.refundAmount().add(refund)));
            });
        }
        return new ArrayList<>(byDate.values());
    }

    private AssistantMerchantSalesTrendVO.Comparison buildSalesComparison(
            List<Long> merchantIds,
            LocalDate currentPeriodStart,
            int days,
            AssistantMerchantSalesAggregateDTO current,
            BigDecimal currentNetSales
    ) {
        LocalDate previousPeriodEnd = currentPeriodStart.minusDays(1);
        LocalDate previousPeriodStart = currentPeriodStart.minusDays(days);
        AssistantMerchantSalesAggregateDTO previous = aggregateSales(
                merchantIds, previousPeriodStart.atStartOfDay(), currentPeriodStart.atStartOfDay());
        long previousOrderCount = safeCount(previous.getOrderCount());
        if (previousOrderCount == 0L) {
            return null;
        }
        long currentPaidCount = safeCount(current.getPaidOrderCount());
        long previousPaidCount = safeCount(previous.getPaidOrderCount());
        BigDecimal previousNetSales = nullToZero(previous.getGrossSalesAmount()).subtract(nullToZero(previous.getRefundAmount()));
        return new AssistantMerchantSalesTrendVO.Comparison(
                previousPeriodStart, previousPeriodEnd, previousOrderCount, previousPaidCount, previousNetSales,
                changeRate(BigDecimal.valueOf(currentPaidCount), BigDecimal.valueOf(previousPaidCount)),
                changeRate(currentNetSales, previousNetSales),
                rate(safeCount(current.getRefundOrderCount()), currentPaidCount)
                        .subtract(rate(safeCount(previous.getRefundOrderCount()), previousPaidCount)));
    }

    private AssistantMerchantSalesTrendVO emptySalesTrend(
            int days, LocalDate periodStart, LocalDate periodEnd, LocalDateTime queriedAt
    ) {
        List<AssistantMerchantSalesTrendVO.DailySales> dailySales = new ArrayList<>();
        for (LocalDate date = periodStart; !date.isAfter(periodEnd); date = date.plusDays(1)) {
            dailySales.add(new AssistantMerchantSalesTrendVO.DailySales(date, 0, BigDecimal.ZERO, BigDecimal.ZERO));
        }
        return new AssistantMerchantSalesTrendVO(
                days, periodStart, periodEnd, 0, 0, 0,
                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, 0, BigDecimal.ZERO,
                dailySales, List.of(), null, queriedAt);
    }

    private int normalizeTrendDays(String value) {
        String normalized = value == null ? "7" : value.trim();
        if (!"7".equals(normalized) && !"30".equals(normalized)) {
            throw new BusinessException("趋势周期仅支持7天或30天");
        }
        return Integer.parseInt(normalized);
    }

    private int normalizeTopLimit(Integer limit) {
        int normalized = limit == null ? 5 : limit;
        if (normalized < 1 || normalized > 5) {
            throw new BusinessException("热销菜数量必须在1到5之间");
        }
        return normalized;
    }

    private AssistantMerchantSalesAggregateDTO aggregateSales(
            List<Long> merchantIds, LocalDateTime periodStart, LocalDateTime periodEnd
    ) {
        AssistantMerchantSalesAggregateDTO total = new AssistantMerchantSalesAggregateDTO();
        for (List<Long> batch : batches(merchantIds)) {
            AssistantMerchantSalesAggregateDTO current = orderMapper.aggregateAssistantMerchantSales(
                    batch, PAID_STATUSES, COMPLETED_STATUSES, OrderStatus.REFUNDED, periodStart, periodEnd);
            mergeSalesAggregate(total, current == null ? new AssistantMerchantSalesAggregateDTO() : current);
        }
        return total;
    }

    private void mergeSalesAggregate(AssistantMerchantSalesAggregateDTO target, AssistantMerchantSalesAggregateDTO source) {
        target.setOrderCount(safeCount(target.getOrderCount()) + safeCount(source.getOrderCount()));
        target.setPaidOrderCount(safeCount(target.getPaidOrderCount()) + safeCount(source.getPaidOrderCount()));
        target.setCompletedOrderCount(safeCount(target.getCompletedOrderCount()) + safeCount(source.getCompletedOrderCount()));
        target.setRefundOrderCount(safeCount(target.getRefundOrderCount()) + safeCount(source.getRefundOrderCount()));
        target.setGrossSalesAmount(nullToZero(target.getGrossSalesAmount()).add(nullToZero(source.getGrossSalesAmount())));
        target.setRefundAmount(nullToZero(target.getRefundAmount()).add(nullToZero(source.getRefundAmount())));
    }

    private List<AssistantMerchantSalesTrendVO.TopDish> buildTopDishes(
            List<Long> merchantIds, LocalDateTime periodStart, LocalDateTime periodEnd, int topLimit
    ) {
        // dishId 全局唯一且只属于一家店，不会跨店铺批次拆散；各批 TOPN 合并后仍能得到全局 TOPN。
        Map<Long, AssistantMerchantTopDishRowDTO> byDishId = new LinkedHashMap<>();
        for (List<Long> batch : batches(merchantIds)) {
            List<AssistantMerchantTopDishRowDTO> rows = orderItemMapper.selectAssistantMerchantTopDishes(
                    batch, TOP_DISH_STATUSES, periodStart, periodEnd, OrderStatus.REFUNDED, topLimit);
            if (rows == null) {
                continue;
            }
            for (AssistantMerchantTopDishRowDTO row : rows) {
                if (row == null || row.getDishId() == null) {
                    continue;
                }
                byDishId.put(row.getDishId(), row);
            }
        }
        return byDishId.values().stream()
                .sorted((left, right) -> {
                    int count = Long.compare(safeCount(right.getSalesCount()), safeCount(left.getSalesCount()));
                    if (count != 0) {
                        return count;
                    }
                    int amount = nullToZero(right.getSalesAmount()).compareTo(nullToZero(left.getSalesAmount()));
                    if (amount != 0) {
                        return amount;
                    }
                    return Long.compare(right.getDishId(), left.getDishId());
                })
                .limit(topLimit)
                .map(AssistantMerchantVoMapper.INSTANCE::toTopDish)
                .toList();
    }

    private long safeCount(Number count) {
        return count == null ? 0L : count.longValue();
    }

    private BigDecimal nullToZero(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }

    private BigDecimal averageAmount(BigDecimal amount, long count) {
        return count == 0L ? BigDecimal.ZERO : amount.divide(BigDecimal.valueOf(count), 2, RoundingMode.HALF_UP);
    }

    private BigDecimal rate(long numerator, long denominator) {
        return denominator == 0L ? BigDecimal.ZERO : BigDecimal.valueOf(numerator)
                .multiply(BigDecimal.valueOf(100)).divide(BigDecimal.valueOf(denominator), 2, RoundingMode.HALF_UP);
    }

    private BigDecimal changeRate(BigDecimal current, BigDecimal previous) {
        if (previous == null || previous.compareTo(BigDecimal.ZERO) == 0) {
            return null;
        }
        return current.subtract(previous).multiply(BigDecimal.valueOf(100)).divide(previous.abs(), 2, RoundingMode.HALF_UP);
    }
}
