package com.foodorder.order.vo;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class InternalOrderAdminStatisticsVO {
    private Long orderCount = 0L;
    private Long paidOrderCount = 0L;
    private Long todayOrderCount = 0L;
    private Long todayPaidOrderCount = 0L;
    private BigDecimal totalSalesAmount = BigDecimal.ZERO;
    private BigDecimal refundAmount = BigDecimal.ZERO;
    private BigDecimal netSalesAmount = BigDecimal.ZERO;
    private BigDecimal todaySalesAmount = BigDecimal.ZERO;
    private BigDecimal todayRefundAmount = BigDecimal.ZERO;
    private BigDecimal orderConversionRate = BigDecimal.ZERO;
    private BigDecimal refundRate = BigDecimal.ZERO;
    private List<InternalOrderMerchantStatisticsVO.DailySalesVO> dailySales = new ArrayList<>();

}
