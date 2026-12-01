package com.foodorder.merchant.mapper.projection;

import java.math.BigDecimal;
import lombok.Getter;
import lombok.Setter;

/**
 * 管理后台结算汇总的数据库聚合结果。
 *
 * <p>不同 mapper 的聚合查询只填充自己负责的字段，服务层再将缺失字段按零处理。
 */
@Getter
@Setter
public class AdminSettlementSummaryAggregate {
    private BigDecimal totalAvailableBalance;
    private BigDecimal totalPendingBalance;
    private BigDecimal totalSettledAmount;
    private BigDecimal totalWithdrawnAmount;
    private Long pendingWithdrawCount;
    private BigDecimal pendingWithdrawAmount;
    private Long approvedWithdrawCount;
    private BigDecimal approvedWithdrawAmount;
    private Long rejectedWithdrawCount;
    private BigDecimal todaySettlementAmount;
    private BigDecimal todayRefundAmount;
}
