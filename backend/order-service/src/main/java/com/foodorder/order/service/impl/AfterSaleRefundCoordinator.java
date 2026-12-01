package com.foodorder.order.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.foodorder.common.exception.BusinessException;
import com.foodorder.order.client.dto.MerchantSettlementAdjustmentDTO;
import com.foodorder.order.client.dto.PaymentPartialRefundRequestDTO;
import com.foodorder.order.client.dto.PaymentRefundSourceDTO;
import com.foodorder.order.client.dto.PointRefundV2DTO;
import com.foodorder.order.client.dto.ProductPartialStockRestoreDTO;
import com.foodorder.order.config.AfterSaleCapabilities;
import com.foodorder.order.dto.AfterSaleRefundCallbackDTO;
import com.foodorder.order.entity.Order;
import com.foodorder.order.entity.OrderAfterSale;
import com.foodorder.order.entity.OrderAfterSaleAccount;
import com.foodorder.order.entity.OrderAfterSaleEffect;
import com.foodorder.order.entity.OrderAfterSaleItem;
import com.foodorder.order.entity.OrderAfterSaleItemBalance;
import com.foodorder.order.entity.OrderChargeSnapshot;
import com.foodorder.order.entity.OrderFulfillment;
import com.foodorder.order.entity.OrderItem;
import com.foodorder.order.mapper.OrderAfterSaleAccountMapper;
import com.foodorder.order.mapper.OrderAfterSaleEffectMapper;
import com.foodorder.order.mapper.OrderAfterSaleItemBalanceMapper;
import com.foodorder.order.mapper.OrderAfterSaleItemMapper;
import com.foodorder.order.mapper.OrderAfterSaleMapper;
import com.foodorder.order.mapper.OrderChargeSnapshotMapper;
import com.foodorder.order.mapper.OrderFulfillmentMapper;
import com.foodorder.order.mapper.OrderItemMapper;
import com.foodorder.order.mapper.OrderMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/** 资金成功只结束自己的售后；后续各效果独立恢复，不再发布旧整单退款事件。 */
@Service
public class AfterSaleRefundCoordinator {
    private final OrderMapper orders;
    private final OrderFulfillmentMapper fulfillment;
    private final OrderChargeSnapshotMapper charges;
    private final OrderItemMapper orderItems;
    private final OrderAfterSaleAccountMapper accounts;
    private final OrderAfterSaleItemBalanceMapper balances;
    private final OrderAfterSaleMapper sales;
    private final OrderAfterSaleItemMapper items;
    private final OrderAfterSaleEffectMapper effects;
    private final AfterSaleEffectOutbox outbox;
    private final TransactionTemplate transactions;
    private final Clock clock;
    private final boolean ready;

    public AfterSaleRefundCoordinator(
            OrderMapper orders,
            OrderFulfillmentMapper fulfillment,
            OrderChargeSnapshotMapper charges,
            OrderItemMapper orderItems,
            OrderAfterSaleAccountMapper accounts,
            OrderAfterSaleItemBalanceMapper balances,
            OrderAfterSaleMapper sales,
            OrderAfterSaleItemMapper items,
            OrderAfterSaleEffectMapper effects,
            AfterSaleEffectOutbox outbox,
            PlatformTransactionManager manager,
            Clock clock,
            AfterSaleCapabilities capabilities) {
        this.orders = orders;
        this.fulfillment = fulfillment;
        this.charges = charges;
        this.orderItems = orderItems;
        this.accounts = accounts;
        this.balances = balances;
        this.sales = sales;
        this.items = items;
        this.effects = effects;
        this.outbox = outbox;
        transactions = new TransactionTemplate(manager);
        this.clock = clock;
        ready = capabilities.ready();
    }

    public com.foodorder.order.vo.AfterSaleRefundFactVO fact(
            Long userId, Long orderId, String afterSaleNo) {
        require(ready, "独立售后迁移未完成");
        return transactions.execute(
                tx -> {
                    var order = orders.lockById(orderId);
                    require(order != null && Objects.equals(userId, order.getUserId()), "退款归属不一致");
                    fulfillment.lock(orderId);
                    var account = accounts.lock(orderId);
                    require(account != null, "退款协议不存在");
                    var sale =
                            sales.selectOne(
                                    new LambdaQueryWrapper<OrderAfterSale>()
                                            .eq(OrderAfterSale::getOrderId, orderId)
                                            .eq(OrderAfterSale::getAfterSaleNo, afterSaleNo));
                    if (sale == null) return null;
                    var result = AfterSaleVoMapper.INSTANCE.refundFact(sale);
                    result.setCumulativeRefundCents(
                            Math.addExact(
                                    Math.addExact(
                                            account.getRefundedGoodsCents(),
                                            account.getRefundedPackagingCents()),
                                    account.getRefundedDeliveryCents()));
                    return result;
                });
    }

    public void refunded(Long userId, Long orderId, AfterSaleRefundCallbackDTO callback) {
        require(ready, "独立售后迁移未完成");
        transactions.executeWithoutResult(
                tx -> {
                    Order order = orders.lockById(orderId);
                    require(order != null && Objects.equals(order.getUserId(), userId), "退款归属不一致");
                    OrderFulfillment state = fulfillment.lock(orderId);
                    OrderAfterSaleAccount account = accounts.lock(orderId);
                    require(state != null && account != null, "退款协议不存在");
                    OrderAfterSale sale =
                            sales.selectOne(
                                    new LambdaQueryWrapper<OrderAfterSale>()
                                            .eq(
                                                    OrderAfterSale::getAfterSaleNo,
                                                    callback.afterSaleNo())
                                            .last("FOR UPDATE"));
                    require(
                            sale != null
                                    && Objects.equals(sale.getOrderId(), orderId)
                                    && Objects.equals(sale.getUserId(), userId)
                                    && Objects.equals(sale.getPayNo(), callback.payNo())
                                    && Objects.equals(sale.getPayAttempt(), callback.payAttempt())
                                    && Objects.equals(
                                            sale.getPaymentRequestNo(), callback.requestNo())
                                    && callback.amount() != null
                                    && sale.getUserRefund().compareTo(callback.amount()) == 0
                                    && callback.amount().signum() > 0
                                    && callback.refundNo() != null
                                    && callback.refundNo().matches("[A-Za-z0-9_-]{1,64}"),
                            "退款回传与原批准方案不一致");
                    if ("REFUNDED".equals(sale.getStatus())) {
                        require(
                                Objects.equals(sale.getRefundNo(), callback.refundNo()),
                                "退款到账证据已变化");
                        return;
                    }
                    require("REFUND_PROCESSING".equals(sale.getStatus()), "退款指令尚未生效");
                    sale.setRefundNo(callback.refundNo());
                    sale.setRefundedTime(now());
                    sale.setStatus("REFUNDED");
                    complete(order, state, account, sale);
                    effects.update(
                            null,
                            new UpdateWrapper<OrderAfterSaleEffect>()
                                    .eq("order_id", orderId)
                                    .eq("after_sale_id", sale.getId())
                                    .eq("effect_kind", "REFUND")
                                    .set("status", "SUCCESS")
                                    .set("claim_token", null)
                                    .set("claim_until", null)
                                    .set("last_error", null)
                                    .set("next_retry_time", null)
                                    .set("update_time", now()));
                });
    }

    /** 冻结结果已作为本地事实保存，随后才生成稳定退款指令；零实付直接消耗资源额度。 */
    void frozen(Long effectId, String claim) {
        transactions.executeWithoutResult(
                tx -> {
                    OrderAfterSaleEffect hint = effects.selectById(effectId);
                    require(hint != null, "冻结效果不存在");
                    Order order = orders.lockById(hint.getOrderId());
                    OrderFulfillment state = fulfillment.lock(order.getId());
                    OrderAfterSaleAccount account = accounts.lock(order.getId());
                    OrderAfterSale sale = sales.lock(hint.getAfterSaleId());
                    OrderAfterSaleEffect effect = effects.lock(effectId);
                    if (!owned(effect, claim)) return;
                    require(
                            sale != null
                                    && "REFUND_PENDING".equals(sale.getStatus())
                                    && Objects.equals(account.getActiveAfterSaleId(), sale.getId()),
                            "冻结结果的批准方案已变化");
                    effectSuccess(effectId, claim);
                    sale.setStatus("REFUND_PROCESSING");
                    if (sale.getUserRefund().signum() == 0) {
                        sale.setStatus("RESOURCE_COMPLETED");
                        complete(order, state, account, sale);
                    } else {
                        if (sale.getPayNo() == null) {
                            outbox.enqueue(
                                    order.getId(),
                                    sale.getId(),
                                    sale.getAfterSaleNo(),
                                    "PAYMENT_SOURCE",
                                    new SourcePayload(order.getUserId(), order.getId()),
                                    now());
                        } else {
                            enqueueRefund(sale);
                        }
                        sale.setRowVersion(sale.getRowVersion() + 1);
                        sale.setUpdateTime(now());
                        require(sales.updateById(sale) == 1, "退款指令保存失败");
                    }
                });
    }

    /** 原支付查询在效果领取后的事务外执行；同一方案只绑定一次原支付尝试。 */
    void paymentSource(Long effectId, String claim, PaymentRefundSourceDTO source) {
        transactions.executeWithoutResult(
                tx -> {
                    var hint = effects.selectById(effectId);
                    require(hint != null, "原支付查询效果不存在");
                    var order = orders.lockById(hint.getOrderId());
                    fulfillment.lock(order.getId());
                    var account = accounts.lock(order.getId());
                    var sale = sales.lock(hint.getAfterSaleId());
                    var effect = effects.lock(effectId);
                    if (!owned(effect, claim)) return;
                    require(
                            sale != null
                                    && "REFUND_PROCESSING".equals(sale.getStatus())
                                    && Objects.equals(account.getActiveAfterSaleId(), sale.getId()),
                            "原支付查询方案已变化");
                    if (source == null
                            || !Objects.equals(source.getOrderId(), order.getId())
                            || source.getPayNo() == null
                            || !source.getPayNo().matches("[A-Za-z0-9_-]{1,64}")
                            || source.getPayAttempt() == null
                            || source.getPayAttempt() < 1
                            || !"PAID".equals(source.getStatus())
                            || source.getAmount() == null
                            || source.getAmount().compareTo(order.getTotalAmount()) != 0
                            || source.getAmount().compareTo(sale.getUserRefund()) < 0)
                        throw new IllegalStateException("Original payment evidence mismatch");
                    long changed =
                            sales.selectCount(
                                    new LambdaQueryWrapper<OrderAfterSale>()
                                            .eq(OrderAfterSale::getOrderId, order.getId())
                                            .isNotNull(OrderAfterSale::getPayNo)
                                            .and(
                                                    w ->
                                                            w.ne(
                                                                            OrderAfterSale
                                                                                    ::getPayNo,
                                                                            source.getPayNo())
                                                                    .or()
                                                                    .isNull(
                                                                            OrderAfterSale
                                                                                    ::getPayAttempt)
                                                                    .or()
                                                                    .ne(
                                                                            OrderAfterSale
                                                                                    ::getPayAttempt,
                                                                            source
                                                                                    .getPayAttempt())));
                    if (changed > 0)
                        throw new IllegalStateException("Original payment attempt changed");
                    sale.setPayNo(source.getPayNo());
                    sale.setPayAttempt(source.getPayAttempt());
                    sale.setPaymentRequestNo("ASV2_" + sale.getAfterSaleNo());
                    sale.setRowVersion(sale.getRowVersion() + 1);
                    sale.setUpdateTime(now());
                    require(sales.updateById(sale) == 1, "原支付身份保存失败");
                    enqueueRefund(sale);
                    effectSuccess(effectId, claim);
                });
    }

    private void enqueueRefund(OrderAfterSale sale) {
        PaymentPartialRefundRequestDTO request = new PaymentPartialRefundRequestDTO();
        request.setOrderId(sale.getOrderId());
        request.setAfterSaleNo(sale.getAfterSaleNo());
        request.setRequestNo(sale.getPaymentRequestNo());
        request.setPayNo(sale.getPayNo());
        request.setPayAttempt(sale.getPayAttempt());
        request.setAmount(sale.getUserRefund());
        request.setReason("独立售后：" + sale.getReasonCode());
        outbox.enqueue(
                sale.getOrderId(),
                sale.getId(),
                sale.getAfterSaleNo(),
                "REFUND",
                new RefundPayload(sale.getUserId(), request),
                now());
    }

    private void complete(
            Order order,
            OrderFulfillment state,
            OrderAfterSaleAccount account,
            OrderAfterSale sale) {
        require(Objects.equals(account.getActiveAfterSaleId(), sale.getId()), "活跃售后归属已变化");
        OrderChargeSnapshot charge = charges.selectById(order.getId());
        require(charge != null, "原冻结费用不存在");
        List<OrderAfterSaleItem> selected =
                items.selectList(
                        new LambdaQueryWrapper<OrderAfterSaleItem>()
                                .eq(OrderAfterSaleItem::getAfterSaleId, sale.getId())
                                .orderByAsc(OrderAfterSaleItem::getOrderItemId)
                                .last("LIMIT 100"));
        for (OrderAfterSaleItem item : selected) {
            OrderItem original = orderItems.selectById(item.getOrderItemId());
            require(
                    original != null && Objects.equals(original.getOrderId(), order.getId()),
                    "售后商品归属异常");
            OrderAfterSaleItemBalance balance = balances.selectById(item.getOrderItemId());
            int prior = balance == null ? 0 : balance.getRefundedQuantity();
            require(
                    item.getFirstUnitNo() == prior + 1
                            && prior + item.getQuantity() <= original.getQuantity(),
                    "售后原数量已变化");
            if (balance == null) {
                balance = new OrderAfterSaleItemBalance();
                balance.setOrderId(order.getId());
                balance.setOrderItemId(item.getOrderItemId());
                balance.setRefundedQuantity(item.getQuantity());
                balance.setUpdateTime(now());
                require(balances.insert(balance) == 1, "售后数量保存失败");
            } else {
                balance.setRefundedQuantity(prior + item.getQuantity());
                balance.setUpdateTime(now());
                require(balances.updateById(balance) == 1, "售后数量保存失败");
            }
            if (Boolean.TRUE.equals(sale.getRestoreStock())) {
                String kind = "STOCK_" + item.getOrderItemId(),
                        request = AfterSaleEffectOutbox.requestNo(sale.getAfterSaleNo(), kind);
                outbox.enqueue(
                        order.getId(),
                        sale.getId(),
                        sale.getAfterSaleNo(),
                        kind,
                        new ProductPartialStockRestoreDTO(
                                order.getId(),
                                original.getDishId(),
                                item.getQuantity(),
                                sale.getAfterSaleNo(),
                                request),
                        now());
            }
        }
        long goods = Math.addExact(account.getRefundedGoodsCents(), cents(sale.getGoodsRefund()));
        long packaging =
                Math.addExact(
                        account.getRefundedPackagingCents(), cents(sale.getPackagingRefund()));
        long delivery =
                Math.addExact(account.getRefundedDeliveryCents(), cents(sale.getDeliveryRefund()));
        long subsidy =
                Math.addExact(
                        account.getRefundedSubsidyCents(),
                        cents(sale.getPlatformSubsidyWithdrawal()));
        BigDecimal originalGoods =
                charge.getGoodsAmount()
                        .subtract(charge.getMerchantDiscount())
                        .subtract(charge.getPlatformDiscount());
        require(
                goods <= cents(originalGoods)
                        && packaging <= cents(charge.getPackagingFee())
                        && delivery <= cents(charge.getDeliveryFee())
                        && subsidy <= cents(charge.getPlatformDiscount()),
                "累计退款超过原冻结金额");
        long next = account.getRowVersion() + 1;
        require(
                accounts.update(
                                null,
                                new UpdateWrapper<OrderAfterSaleAccount>()
                                        .eq("order_id", order.getId())
                                        .eq("row_version", account.getRowVersion())
                                        .set("row_version", next)
                                        .set("active_after_sale_id", null)
                                        .set("refunded_goods_cents", goods)
                                        .set("refunded_packaging_cents", packaging)
                                        .set("refunded_delivery_cents", delivery)
                                        .set("refunded_subsidy_cents", subsidy)
                                        .set("update_time", now()))
                        == 1,
                "售后累计更新失败");
        boolean all =
                packaging == cents(charge.getPackagingFee())
                        && delivery == cents(charge.getDeliveryFee());
        for (OrderItem original :
                orderItems.selectList(
                        new LambdaQueryWrapper<OrderItem>()
                                .eq(OrderItem::getOrderId, order.getId())
                                .last("LIMIT 100"))) {
            OrderAfterSaleItemBalance balance = balances.selectById(original.getId());
            all &=
                    balance != null
                            && Objects.equals(
                                    balance.getRefundedQuantity(), original.getQuantity());
        }
        if (all && !Set.of("COMPLETED", "RECEIVED").contains(order.getStatus())) {
            require(
                    orders.update(
                                    null,
                                    new UpdateWrapper<Order>()
                                            .eq("id", order.getId())
                                            .set("status", "REFUNDED")
                                            .set("update_time", now()))
                            == 1,
                    "订单资源终态保存失败");
        }
        BigDecimal baseline = charge.getTotalAmount().add(charge.getPlatformDiscount());
        outbox.enqueue(
                order.getId(),
                sale.getId(),
                sale.getAfterSaleNo(),
                "MERCHANT_ADJUSTMENT",
                new MerchantSettlementAdjustmentDTO(
                        sale.getMerchantId(),
                        order.getId(),
                        sale.getAfterSaleNo(),
                        AfterSaleEffectOutbox.requestNo(
                                sale.getAfterSaleNo(), "MERCHANT_ADJUSTMENT"),
                        account.getSettlementRuleVersion(),
                        baseline,
                        sale.getUserRefund(),
                        sale.getPlatformSubsidyWithdrawal(),
                        com.foodorder.common.settlement.SettlementRule.isD(
                                                account.getSettlementRuleVersion())
                                        && com.foodorder.common.settlement.SettlementRule.parse(
                                                        account.getSettlementRuleVersion())
                                                .goodsOnly()
                                ? sale.getGoodsRefund().add(sale.getPlatformSubsidyWithdrawal())
                                : null),
                now());
        outbox.enqueue(
                order.getId(),
                sale.getId(),
                sale.getAfterSaleNo(),
                "POINT_REVERSE",
                new PointRefundV2DTO(
                        sale.getUserId(),
                        order.getId(),
                        sale.getAfterSaleNo(),
                        AfterSaleEffectOutbox.requestNo(sale.getAfterSaleNo(), "POINT_REVERSE"),
                        originalGoods,
                        sale.getGoodsRefund()),
                now());
        if (all && "NOT_STARTED".equals(state.getPreparationStatus())) {
            outbox.enqueue(
                    order.getId(),
                    sale.getId(),
                    sale.getAfterSaleNo(),
                    "COUPON_RETURN",
                    new CouponPayload(order.getUserId(), order.getId()),
                    now());
        }
        outbox.enqueue(
                order.getId(),
                sale.getId(),
                sale.getAfterSaleNo(),
                "NOTIFY",
                new NoticePayload(
                        sale.getUserId(),
                        order.getId(),
                        sale.getId(),
                        sale.getUserRefund().signum() > 0 ? "售后退款已到账" : "零实付售后已确认",
                        "商品及费用退款 " + sale.getUserRefund().toPlainString() + " 元；其他处理进度可在售后详情查询"),
                now());
        sale.setRowVersion(sale.getRowVersion() + 1);
        sale.setResourceCompleted(false);
        sale.setUpdateTime(now());
        require(sales.updateById(sale) == 1, "退款事实保存失败");
    }

    void effectSucceeded(Long id, String claim) {
        transactions.executeWithoutResult(
                tx -> {
                    OrderAfterSaleEffect hint = effects.selectById(id);
                    if (hint == null) return;
                    orders.lockById(hint.getOrderId());
                    fulfillment.lock(hint.getOrderId());
                    accounts.lock(hint.getOrderId());
                    OrderAfterSale sale =
                            hint.getAfterSaleId() == 0 ? null : sales.lock(hint.getAfterSaleId());
                    OrderAfterSaleEffect effect = effects.lock(id);
                    if (!owned(effect, claim)) return;
                    effectSuccess(id, claim);
                    if (sale != null
                            && Set.of("REFUNDED", "RESOURCE_COMPLETED")
                                    .contains(sale.getStatus())) {
                        List<OrderAfterSaleEffect> pending =
                                effects.selectList(
                                        new LambdaQueryWrapper<OrderAfterSaleEffect>()
                                                .eq(
                                                        OrderAfterSaleEffect::getOrderId,
                                                        hint.getOrderId())
                                                .eq(
                                                        OrderAfterSaleEffect::getAfterSaleId,
                                                        sale.getId())
                                                .ne(OrderAfterSaleEffect::getEffectKind, "NOTIFY")
                                                .ne(OrderAfterSaleEffect::getStatus, "SUCCESS")
                                                .last("LIMIT 1 FOR UPDATE"));
                        if (pending.isEmpty()) {
                            require(
                                    sales.update(
                                                    null,
                                                    new UpdateWrapper<OrderAfterSale>()
                                                            .eq("id", sale.getId())
                                                            .set("resource_completed", true)
                                                            .set(
                                                                    "row_version",
                                                                    sale.getRowVersion() + 1)
                                                            .set("update_time", now()))
                                            == 1,
                                    "资源进度保存失败");
                        }
                    }
                });
    }

    private void effectSuccess(Long id, String claim) {
        require(
                effects.update(
                                null,
                                new UpdateWrapper<OrderAfterSaleEffect>()
                                        .eq("id", id)
                                        .eq("claim_token", claim)
                                        .eq("status", "PROCESSING")
                                        .set("status", "SUCCESS")
                                        .set("claim_token", null)
                                        .set("claim_until", null)
                                        .set("last_error", null)
                                        .set("next_retry_time", null)
                                        .set("update_time", now()))
                        == 1,
                "效果领取已变化");
    }

    private static boolean owned(OrderAfterSaleEffect effect, String claim) {
        return effect != null
                && "PROCESSING".equals(effect.getStatus())
                && Objects.equals(effect.getClaimToken(), claim);
    }

    private static long cents(BigDecimal money) {
        return money.movePointRight(2).longValueExact();
    }

    private LocalDateTime now() {
        return LocalDateTime.ofInstant(clock.instant(), clock.getZone());
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new BusinessException(409, message);
    }

    public record RefundPayload(Long userId, PaymentPartialRefundRequestDTO request) {}

    public record SourcePayload(Long userId, Long orderId) {}

    public record CouponPayload(Long userId, Long orderId) {}

    public record NoticePayload(
            Long userId, Long orderId, Long afterSaleId, String title, String content) {}
}
