package com.foodorder.order.dto;

import java.math.BigDecimal;
import lombok.Getter;
import lombok.Setter;

/**
 * 订单统计的「一行式聚合」结果载体，对应 {@code OrderMapper.aggregateStatistics} 的单行返回。
 *
 * <p>只承载 SQL 直接数出来的**原始计数与金额**；转化率/退款率/均单价仍在 Java 侧算：
 * 那几个值已有单测钉住期望（60.00 / 40.00 / 28.67，均 HALF_UP scale 2），
 * 挪进 SQL 会让舍入行为依赖数据库实现，且原有回归基线全部失效。
 */
@Getter
@Setter
public class OrderStatisticsAggregateDTO {
    private Long orderCount = 0L;
    private Long paidOrderCount = 0L;
    /** 已退款订单数，退款率的分子。 */
    private Long refundedOrderCount = 0L;
    private Long todayOrderCount = 0L;
    private Long todayPaidOrderCount = 0L;
    private BigDecimal totalSalesAmount = BigDecimal.ZERO;
    private BigDecimal refundAmount = BigDecimal.ZERO;
    private BigDecimal todaySalesAmount = BigDecimal.ZERO;
    private BigDecimal todayRefundAmount = BigDecimal.ZERO;

}
