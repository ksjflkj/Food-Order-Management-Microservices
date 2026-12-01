package com.foodorder.order.service.impl;

import com.foodorder.common.exception.BusinessException;
import com.foodorder.order.config.OrderAfterSaleProperties;
import com.foodorder.order.entity.Order;
import com.foodorder.order.entity.OrderAfterSaleAccount;
import com.foodorder.order.mapper.OrderAfterSaleAccountMapper;
import com.foodorder.order.mapper.OrderFulfillmentMapper;
import org.springframework.stereotype.Component;
import java.time.Clock;
import java.time.LocalDateTime;

/** 在新订单的冻结事务中固定 C 能力和结算规则，既有 B 订单继续原协议。 */
@Component
public class AfterSaleEnrollment {
    public static final String SETTLEMENT_RULE = "ZERO_COMMISSION_SUBSIDY_TO_MERCHANT_V1";
    private final OrderAfterSaleProperties properties;
    private final OrderAfterSaleAccountMapper accounts;
    private final OrderFulfillmentMapper fulfillment;
    private final Clock clock;
    private final OrderOperatingPolicyService operating;

    public AfterSaleEnrollment(
            OrderAfterSaleProperties properties,
            OrderAfterSaleAccountMapper accounts,
            OrderFulfillmentMapper fulfillment,
            Clock clock) {
        this(properties, accounts, fulfillment, clock, null);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public AfterSaleEnrollment(
            OrderAfterSaleProperties properties,
            OrderAfterSaleAccountMapper accounts,
            OrderFulfillmentMapper fulfillment,
            Clock clock,
            OrderOperatingPolicyService operating) {
        this.properties = properties;
        this.accounts = accounts;
        this.fulfillment = fulfillment;
        this.clock = clock;
        this.operating = operating;
    }

    void initialize(Order order) {
        initialize(order, null);
    }

    void initialize(Order order, String settlementRule) {
        if (settlementRule != null && !properties.canApply(order.getMerchantId()))
            throw new BusinessException(409, "账期结算订单依赖独立售后能力");
        if (!properties.canApply(order.getMerchantId())) return;
        if (!Integer.valueOf(2).equals(order.getPricingVersion())
                || fulfillment.selectById(order.getId()) == null) {
            throw new BusinessException("独立售后依赖冻结计价和新履约协议");
        }
        OrderAfterSaleAccount account = new OrderAfterSaleAccount();
        if (settlementRule != null)
            com.foodorder.common.settlement.SettlementRule.parse(settlementRule);
        account.setOrderId(order.getId());
        account.setProtocolVersion(2);
        account.setSettlementRuleVersion(settlementRule == null ? SETTLEMENT_RULE : settlementRule);
        account.setRowVersion(0L);
        account.setRefundedGoodsCents(0L);
        account.setRefundedPackagingCents(0L);
        account.setRefundedDeliveryCents(0L);
        account.setRefundedSubsidyCents(0L);
        LocalDateTime now = LocalDateTime.ofInstant(clock.instant(), clock.getZone());
        account.setCreateTime(now);
        account.setUpdateTime(now);
        if (accounts.insert(account) != 1) throw new BusinessException("独立售后版本保存失败");
        if (settlementRule != null
                && com.foodorder.common.settlement.SettlementRule.parse(settlementRule)
                        .goodsOnly()) {
            if (operating == null) throw new BusinessException(409, "新经营规则能力未安装");
            operating.initialize(order.getId());
        }
    }
}
