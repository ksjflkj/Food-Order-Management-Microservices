package com.foodorder.order.service.impl;

import com.foodorder.common.exception.BusinessException;
import com.foodorder.common.result.OutcomeStatus;
import com.foodorder.common.settlement.SettlementRule;
import com.foodorder.order.config.AfterSaleCapabilities;
import com.foodorder.order.config.AfterSaleHandlingCapabilities;
import com.foodorder.order.config.OrderAfterSaleProperties;
import com.foodorder.order.mapper.OrderAfterSaleAccountMapper;
import com.foodorder.order.mapper.OrderFulfillmentMapper;
import com.foodorder.order.mapper.OrderMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Objects;

/** 释放许可一经提交不撤回；申请与仲裁使用同一订单锁，不能在许可之后重新占用。 */
@Service
public class OrderSettlementReleaseService {
    private final OrderMapper orders;
    private final OrderFulfillmentMapper fulfillment;
    private final OrderAfterSaleAccountMapper accounts;
    private final OrderAfterSaleProperties properties;
    private final Clock clock;
    private final TransactionTemplate transactions;
    private final boolean ready;
    private final boolean handlingReady;
    private final JdbcTemplate jdbc;
    private final boolean exceptionReady;
    private final boolean pickupReady;

    public OrderSettlementReleaseService(
            OrderMapper orders,
            OrderFulfillmentMapper fulfillment,
            OrderAfterSaleAccountMapper accounts,
            OrderAfterSaleProperties properties,
            Clock clock,
            PlatformTransactionManager manager,
            JdbcTemplate jdbc,
            AfterSaleCapabilities capabilities,
            AfterSaleHandlingCapabilities handlingCapabilities) {
        this.orders = orders;
        this.fulfillment = fulfillment;
        this.accounts = accounts;
        this.properties = properties;
        this.clock = clock;
        this.jdbc = jdbc;
        transactions = new TransactionTemplate(manager);
        transactions.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        ready =
                capabilities.ready()
                        && Integer.valueOf(1)
                                .equals(
                                        jdbc.queryForObject(
                                                """
                SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE()
                  AND table_name='order_settlement_release_authorization'
                """,
                                                Integer.class));
        handlingReady = handlingCapabilities.ready();
        exceptionReady =
                Integer.valueOf(1)
                        .equals(
                                jdbc.queryForObject(
                                        "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE() AND table_name='order_fulfillment_issue_handling'",
                                        Integer.class));
        pickupReady =
                Integer.valueOf(1)
                        .equals(
                                jdbc.queryForObject(
                                        "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE() AND table_name='order_pickup_policy'",
                                        Integer.class));
    }

    public boolean authorize(Long orderId, Long merchantId, String ruleVersion) {
        if (!ready) throw new BusinessException(503, "结算释放授权协议尚未迁移", OutcomeStatus.UNKNOWN);
        SettlementRule rule = SettlementRule.parse(ruleVersion);
        return Boolean.TRUE.equals(
                transactions.execute(
                        tx -> {
                            var order = orders.lockById(orderId);
                            require(
                                    order != null
                                            && Objects.equals(order.getMerchantId(), merchantId),
                                    "结算订单归属不一致");
                            var state = fulfillment.lock(orderId);
                            var account = accounts.lock(orderId);
                            require(
                                    state != null
                                            && account != null
                                            && Objects.equals(
                                                    account.getSettlementRuleVersion(),
                                                    ruleVersion),
                                    "原结算协议不一致");
                            if (accounts.settlementReleaseAuthorized(orderId)) return true;
                            if (!"COMPLETED".equals(order.getStatus())
                                    || account.getActiveAfterSaleId() != null) return false;
                            if (pickupReady
                                    && jdbc.queryForObject(
                                                    "SELECT COUNT(*) FROM order_pickup_policy WHERE order_id=?",
                                                    Integer.class,
                                                    orderId)
                                            > 0
                                    && (!"PICKED_UP".equals(state.getDeliveryStatus())
                                            || state.getPickedUpTime() == null
                                            || jdbc.queryForObject(
                                                            "SELECT COUNT(*) FROM order_pickup_case WHERE order_id=? AND stage='CLOSED' AND closed_reason='LEGAL_PICKUP'",
                                                            Integer.class,
                                                            orderId)
                                                    != 1)) return false;
                            if (!Integer.valueOf(0).equals(state.getOpenIssueCount())
                                    || jdbc.queryForObject(
                                                    "SELECT COUNT(*) FROM order_fulfillment_issue WHERE order_id=? AND status='OPEN'",
                                                    Integer.class,
                                                    orderId)
                                            > 0
                                    || exceptionReady
                                            && jdbc.queryForObject(
                                                            "SELECT COUNT(*) FROM order_fulfillment_issue_handling WHERE order_id=? AND handling_status<>'RESOLVED'",
                                                            Integer.class,
                                                            orderId)
                                                    > 0) return false;
                            LocalDateTime basis =
                                    rule.goodsOnly()
                                            ? ("PICKUP".equals(state.getFulfillmentMode())
                                                    ? state.getPickedUpTime()
                                                    : state.getDeliveredTime())
                                            : order.getCompletedTime();
                            require(basis != null, "原售后窗口起算事实缺失");
                            LocalDateTime deadline =
                                    rule.goodsOnly()
                                            ? basis.plusHours(24)
                                            : basis.plus(properties.completedWindow());
                            // 截止点仍可申请；只有严格越过窗口才可封存，避免两个入口在边界同时成功。
                            if (!LocalDateTime.now(clock).isAfter(deadline)) return false;
                            LocalDateTime utc =
                                    LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
                            if (accounts.hasPendingSettlementAfterSale(orderId)
                                    || handlingReady
                                            && accounts.hasOpenArbitrationWindow(orderId, utc))
                                return false;
                            require(
                                    accounts.authorizeSettlementRelease(
                                                    orderId,
                                                    merchantId,
                                                    ruleVersion,
                                                    account.getRowVersion(),
                                                    utc)
                                            == 1,
                                    "结算释放授权保存失败");
                            return true;
                        }));
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new BusinessException(409, message);
    }
}
