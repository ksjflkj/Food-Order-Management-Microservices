package com.foodorder.aichat.client.dto;

import java.math.BigDecimal;
import java.util.List;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class AdminDashboardDTO {
    private Long userCount;
    private Long merchantCount;
    private Long activeMerchantCount;
    private Long dishCount;
    private Long orderCount;
    private Long paidOrderCount;
    private BigDecimal totalSalesAmount;
    private BigDecimal refundAmount;
    private BigDecimal netSalesAmount;
    private Long todayOrderCount;
    private Long todayPaidOrderCount;
    private BigDecimal todaySalesAmount;
    private BigDecimal todayRefundAmount;
    private BigDecimal orderConversionRate;
    private BigDecimal refundRate;
    private List<DailySalesDTO> dailySales;

    @Getter
    @Setter
    public static class DailySalesDTO {
        private String date;
        private BigDecimal totalAmount;
        private Integer orderCount;

    }
}
