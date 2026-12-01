package com.foodorder.order.service.impl;

import com.foodorder.common.exception.BusinessException;
import com.foodorder.order.config.OrderAfterSaleProperties;
import com.foodorder.order.mapper.OrderAfterSaleAccountMapper;
import org.springframework.stereotype.Service;

/** 所有履约及旧退款写入口共用的售后占用边界。 */
@Service
public class AfterSaleGuard {
    private final OrderAfterSaleAccountMapper accounts;
    private final com.foodorder.order.mapper.OrderAfterSaleItemBalanceMapper balances;
    private final boolean ready;

    public AfterSaleGuard(
            OrderAfterSaleProperties properties, OrderAfterSaleAccountMapper accounts) {
        this.accounts = accounts;
        this.balances = null;
        this.ready = properties.enabled();
    }

    public AfterSaleGuard(
            OrderAfterSaleProperties properties,
            OrderAfterSaleAccountMapper accounts,
            com.foodorder.order.config.AfterSaleCapabilities capabilities) {
        this(properties, accounts, capabilities, null);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public AfterSaleGuard(
            OrderAfterSaleProperties properties,
            OrderAfterSaleAccountMapper accounts,
            com.foodorder.order.config.AfterSaleCapabilities capabilities,
            com.foodorder.order.mapper.OrderAfterSaleItemBalanceMapper balances) {
        this.accounts = accounts;
        this.balances = balances;
        this.ready = capabilities.ready();
    }

    public boolean enabled() {
        return ready;
    }

    public boolean active(Long orderId) {
        if (!enabled()) return false;
        var account = accounts.lock(orderId);
        return account != null && account.getActiveAfterSaleId() != null;
    }

    public void requireLegacy(Long orderId) {
        if (enabled() && accounts.selectById(orderId) != null) {
            throw new BusinessException(409, "该订单已使用独立售后，请进入售后记录处理");
        }
    }

    public boolean hasHistory(Long orderId) {
        if (!enabled()) return false;
        var account = accounts.lock(orderId);
        return account != null && account.getRowVersion() > 0;
    }

    // 全商品已处理后不再新增评价；部分商品退款保留评价资格，费用不决定商品体验。
    public Eligibility eligibility(Long orderId, boolean checkReview) {
        if (!ready) return new Eligibility(false, false, true);
        var account = accounts.selectById(orderId);
        if (account == null) return new Eligibility(false, false, true);
        return new Eligibility(
                true,
                account.getRowVersion() > 0,
                !checkReview || balances == null || balances.remainingItems(orderId) > 0,
                account.getSettlementRuleVersion());
    }

    // 查询页与正式售后使用同一原规则，人工确认不能延长送达/核销窗口。
    static java.time.LocalDateTime afterSalesDeadline(
            com.foodorder.order.entity.Order order,
            Eligibility eligibility,
            java.time.LocalDateTime legacy) {
        if (eligibility.settlementRuleVersion() == null
                || !eligibility.settlementRuleVersion().startsWith("D2_")) return legacy;
        var delivered =
                "PICKUP".equals(order.getFulfillmentMode())
                        ? order.getPickedUpTime()
                        : order.getDeliveredTime();
        return delivered == null ? null : delivered.plusHours(24);
    }

    public record Eligibility(
            boolean enrolled, boolean history, boolean canReview, String settlementRuleVersion) {
        public Eligibility(boolean enrolled, boolean history, boolean canReview) {
            this(enrolled, history, canReview, null);
        }
    }
}
