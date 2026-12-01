package com.foodorder.order.service.impl;

import com.foodorder.order.client.dto.MerchantSettlementBaselineDTO;
import com.foodorder.order.client.dto.PointOrderRewardV2DTO;
import com.foodorder.order.config.AfterSaleCapabilities;
import com.foodorder.order.entity.Order;
import com.foodorder.order.entity.OrderAfterSaleAccount;
import com.foodorder.order.entity.OrderChargeSnapshot;
import com.foodorder.order.mapper.OrderAfterSaleAccountMapper;
import com.foodorder.order.mapper.OrderChargeSnapshotMapper;
import com.foodorder.order.mapper.OrderFulfillmentMapper;
import com.foodorder.order.mapper.OrderMapper;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Set;

@Component
public class AfterSaleCompletionCoordinator {
    private final OrderMapper orders;
    private final OrderFulfillmentMapper fulfillment;
    private final OrderAfterSaleAccountMapper accounts;
    private final OrderChargeSnapshotMapper charges;
    private final AfterSaleEffectOutbox outbox;
    private final TransactionTemplate transactions;
    private final Clock clock;
    private final boolean ready;

    public AfterSaleCompletionCoordinator(
            OrderMapper orders,
            OrderFulfillmentMapper fulfillment,
            OrderAfterSaleAccountMapper accounts,
            OrderChargeSnapshotMapper charges,
            AfterSaleEffectOutbox outbox,
            PlatformTransactionManager manager,
            Clock clock,
            AfterSaleCapabilities capabilities) {
        this.orders = orders;
        this.fulfillment = fulfillment;
        this.accounts = accounts;
        this.charges = charges;
        this.outbox = outbox;
        transactions = new TransactionTemplate(manager);
        this.clock = clock;
        ready = capabilities.ready();
    }

    public boolean register(Long orderId) {
        if (!ready) return false;
        return Boolean.TRUE.equals(
                transactions.execute(
                        tx -> {
                            Order order = orders.lockById(orderId);
                            if (order == null)
                                throw new IllegalStateException("Completion order missing");
                            fulfillment.lock(orderId);
                            OrderAfterSaleAccount account = accounts.lock(orderId);
                            if (account == null) return false;
                            if (!Set.of("COMPLETED", "RECEIVED").contains(order.getStatus()))
                                return true;
                            OrderChargeSnapshot charge = charges.selectById(orderId);
                            boolean settlementD =
                                    com.foodorder.common.settlement.SettlementRule.isD(
                                            account.getSettlementRuleVersion());
                            if (settlementD)
                                com.foodorder.common.settlement.SettlementRule.parse(
                                        account.getSettlementRuleVersion());
                            if (charge == null
                                    || !settlementD
                                            && !AfterSaleEnrollment.SETTLEMENT_RULE.equals(
                                                    account.getSettlementRuleVersion()))
                                throw new IllegalStateException(
                                        "Frozen completion financial rule missing");
                            LocalDateTime now =
                                    LocalDateTime.ofInstant(clock.instant(), clock.getZone());
                            String source = "COMPLETE_" + orderId;
                            var baseline =
                                    new MerchantSettlementBaselineDTO(
                                            order.getMerchantId(),
                                            orderId,
                                            AfterSaleEffectOutbox.requestNo(source, "BASELINE"),
                                            account.getSettlementRuleVersion(),
                                            charge.getTotalAmount(),
                                            charge.getPlatformDiscount());
                            if (settlementD) {
                                LocalDateTime completedAt =
                                        order.getCompletedTime() != null
                                                ? order.getCompletedTime()
                                                : order.getReceivedTime();
                                if (completedAt == null)
                                    throw new IllegalStateException(
                                            "Frozen completion time missing");
                                // Existing order timestamps use the order clock zone; D's
                                // cross-service instant is UTC.
                                completedAt =
                                        completedAt
                                                .atZone(clock.getZone())
                                                .withZoneSameInstant(java.time.ZoneOffset.UTC)
                                                .toLocalDateTime();
                                baseline =
                                        new MerchantSettlementBaselineDTO(
                                                baseline.merchantId(),
                                                orderId,
                                                baseline.requestNo(),
                                                baseline.ruleVersion(),
                                                baseline.userPaid(),
                                                baseline.platformSubsidy(),
                                                charge.getGoodsAmount(),
                                                charge.getMerchantDiscount(),
                                                charge.getPackagingFee(),
                                                charge.getDeliveryFee(),
                                                completedAt);
                            }
                            outbox.enqueue(orderId, 0L, source, "BASELINE", baseline, now);
                            outbox.enqueue(
                                    orderId,
                                    0L,
                                    source,
                                    "POINT_AWARD",
                                    new PointOrderRewardV2DTO(
                                            order.getUserId(),
                                            orderId,
                                            AfterSaleEffectOutbox.requestNo(source, "POINT_AWARD"),
                                            charge.getGoodsAmount()
                                                    .subtract(charge.getMerchantDiscount())
                                                    .subtract(charge.getPlatformDiscount())),
                                    now);
                            return true;
                        }));
    }
}
