package com.foodorder.order.vo;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class InternalOrderMerchantStatisticsVO {
    private Long orderCount = 0L;
    private Long paidOrderCount = 0L;
    private Long todayOrderCount = 0L;
    private Long todayPaidOrderCount = 0L;
    private BigDecimal totalSalesAmount = BigDecimal.ZERO;
    private BigDecimal refundAmount = BigDecimal.ZERO;
    private BigDecimal netSalesAmount = BigDecimal.ZERO;
    private BigDecimal todaySalesAmount = BigDecimal.ZERO;
    private BigDecimal todayRefundAmount = BigDecimal.ZERO;
    private BigDecimal averageOrderAmount = BigDecimal.ZERO;
    private BigDecimal orderConversionRate = BigDecimal.ZERO;
    private BigDecimal refundRate = BigDecimal.ZERO;
    private List<DailySalesVO> dailySales = new ArrayList<>();
    private List<HotDishVO> hotDishes = new ArrayList<>();

    @Getter
    @Setter
    public static class DailySalesVO {
        private String date;
        private BigDecimal totalAmount = BigDecimal.ZERO;
        private Integer orderCount = 0;

    }

    @Getter
    @Setter
    public static class HotDishVO {
        private Long dishId;
        private String dishName;
        private Integer salesCount = 0;

    }
}
