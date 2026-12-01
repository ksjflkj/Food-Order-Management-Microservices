package com.foodorder.order.vo;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

public record AssistantMerchantSalesTrendVO(
        int days,
        LocalDate periodStart,
        LocalDate periodEnd,
        long orderCount,
        long paidOrderCount,
        long completedOrderCount,
        BigDecimal netSalesAmount,
        BigDecimal averageOrderAmount,
        BigDecimal refundAmount,
        long refundOrderCount,
        BigDecimal refundRate,
        List<DailySales> dailySales,
        List<TopDish> topDishes,
        Comparison comparison,
        LocalDateTime queriedAt
) {
    public AssistantMerchantSalesTrendVO {
        dailySales = dailySales == null ? List.of() : List.copyOf(dailySales);
        topDishes = topDishes == null ? List.of() : List.copyOf(topDishes);
    }

    public record DailySales(
            LocalDate date,
            long paidOrderCount,
            BigDecimal netSalesAmount,
            BigDecimal refundAmount
    ) {
    }

    public record TopDish(
            Long dishId,
            String dishName,
            long salesCount,
            BigDecimal salesAmount
    ) {
    }

    public record Comparison(
            LocalDate previousPeriodStart,
            LocalDate previousPeriodEnd,
            long previousOrderCount,
            long previousPaidOrderCount,
            BigDecimal previousNetSalesAmount,
            BigDecimal paidOrderCountChangeRate,
            BigDecimal netSalesAmountChangeRate,
            BigDecimal refundRateChangePoints
    ) {
    }
}
