package com.foodorder.aichat.client.dto;

import java.math.BigDecimal;
import java.util.List;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class MerchantStatisticsDTO {
    private Long orderCount;
    private Long paidOrderCount;
    private BigDecimal totalSalesAmount;
    private BigDecimal refundAmount;
    private BigDecimal netSalesAmount;
    private Long todayOrderCount;
    private Long todayPaidOrderCount;
    private BigDecimal todaySalesAmount;
    private BigDecimal todayRefundAmount;
    private BigDecimal averageOrderAmount;
    private BigDecimal orderConversionRate;
    private BigDecimal refundRate;
    private List<DailySalesDTO> dailySales;
    private List<HotDishDTO> hotDishes;

    @Getter
    @Setter
    public static class DailySalesDTO {
        private String date;
        private BigDecimal totalAmount;
        private Integer orderCount;

    }

    @Getter
    @Setter
    public static class HotDishDTO {
        private Long dishId;
        private String dishName;
        private Integer salesCount;

    }
}
