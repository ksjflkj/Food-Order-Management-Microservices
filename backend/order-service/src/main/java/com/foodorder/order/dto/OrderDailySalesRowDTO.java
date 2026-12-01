package com.foodorder.order.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import lombok.Getter;
import lombok.Setter;

/**
 * 近 7 天成交趋势的一行（按日分组）。
 *
 * <p>只回有成交的那些天，缺的天由 Java 侧补零——补零逻辑已有单测覆盖，
 * 且「7 天窗口恒定长度」是展示契约，不该依赖 SQL 生成日历序列。
 */
@Getter
@Setter
public class OrderDailySalesRowDTO {
    private LocalDate salesDate;
    private Integer orderCount = 0;
    private BigDecimal totalAmount = BigDecimal.ZERO;

}
