package com.foodorder.order.service.impl;

import com.foodorder.order.config.FulfillmentResolutionCapabilities;
import com.foodorder.order.config.FulfillmentResolutionProperties;
import com.foodorder.order.vo.FulfillmentResolutionVO;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.jdbc.core.DataClassRowMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

import static com.foodorder.order.service.impl.FulfillmentExceptionService.require;

/** 只读取原资金事实及追加引用；调用方持有订单→履约→售后账户锁。 */
@Component
@EnableConfigurationProperties(FulfillmentResolutionProperties.class)
public class FulfillmentResolutionLedger {
    private final JdbcTemplate jdbc;
    private final FulfillmentResolutionCapabilities capabilities;
    private final FulfillmentResolutionProperties properties;
    private final Clock clock;

    public FulfillmentResolutionLedger(
            JdbcTemplate jdbc,
            FulfillmentResolutionCapabilities capabilities,
            FulfillmentResolutionProperties properties,
            Clock clock) {
        this.jdbc = jdbc;
        this.capabilities = capabilities;
        this.properties = properties;
        this.clock = clock;
    }

    boolean ready() {
        return capabilities.ready();
    }

    void link(
            Long orderId,
            String target,
            Long id,
            Long saleId,
            String source,
            String role,
            Long actor,
            String request,
            String basis) {
        require(
                count(
                                "SELECT COUNT(*) FROM order_after_sale WHERE id=? AND order_id=?",
                                saleId,
                                orderId)
                        == 1,
                "关联售后不属于该订单");
        jdbc.update(
                """
                INSERT INTO order_fulfillment_after_sale_link(order_id,target_type,target_id,after_sale_id,source,actor_type,actor_id,request_no,basis,created_at_utc)
                SELECT ?,?,?,?,?,?,?,?,?,? WHERE NOT EXISTS(SELECT 1 FROM order_fulfillment_after_sale_link WHERE order_id=? AND target_type=? AND target_id=? AND after_sale_id=?)
                """,
                orderId,
                target,
                id,
                saleId,
                source,
                role,
                actor,
                request,
                basis,
                now(),
                orderId,
                target,
                id,
                saleId);
        watch(orderId);
    }

    void discoverPickup(Long orderId) {
        if (!ready() || !properties.scanEnabled()) return;
        var ids =
                jdbc.queryForList(
                        "SELECT s.id FROM order_after_sale s WHERE s.order_id=? AND NOT EXISTS(SELECT 1 FROM order_fulfillment_after_sale_link l WHERE l.order_id=s.order_id AND l.target_type='PICKUP_CASE' AND l.target_id=s.order_id AND l.after_sale_id=s.id) ORDER BY s.id LIMIT 100",
                        Long.class,
                        orderId);
        for (Long id : ids)
            link(
                    orderId,
                    "PICKUP_CASE",
                    orderId,
                    id,
                    "ORIGINAL_AFTER_SALE",
                    "SYSTEM",
                    0L,
                    "auto-" + id,
                    "同一原订单已存在的独立售后，沿原身份恢复");
    }

    void watch(Long id) {
        jdbc.update(
                "INSERT INTO order_fulfillment_resolution_watch(order_id,next_scan_at_utc) VALUES(?,?) ON DUPLICATE KEY UPDATE next_scan_at_utc=VALUES(next_scan_at_utc)",
                id,
                now());
    }

    boolean linksSettled(Long orderId, String type, Long id) {
        if (!ready()) return false;
        var ids =
                jdbc.queryForList(
                        "SELECT l.after_sale_id FROM order_fulfillment_after_sale_link l JOIN order_after_sale s ON s.id=l.after_sale_id AND s.order_id=l.order_id WHERE l.order_id=? AND l.target_type=? AND l.target_id=? AND s.status NOT IN ('WITHDRAWN','REJECTED','CLOSED_NO_REFUND') ORDER BY l.after_sale_id LIMIT 101",
                        Long.class,
                        orderId,
                        type,
                        id);
        return !ids.isEmpty() && ids.size() <= 100 && ids.stream().allMatch(this::settled);
    }

    private boolean settled(Long id) {
        return count(
                        """
                SELECT COUNT(*) FROM order_after_sale s WHERE s.id=? AND s.resource_completed=TRUE
                  AND ((s.status='REFUNDED' AND s.user_refund>0 AND s.refund_no IS NOT NULL AND s.refunded_time IS NOT NULL AND s.pay_no IS NOT NULL AND s.pay_attempt>0)
                    OR (s.status='RESOURCE_COMPLETED' AND s.user_refund=0))
                  AND NOT EXISTS(SELECT 1 FROM order_after_sale_effect e WHERE e.after_sale_id=s.id AND e.effect_kind<>'NOTIFY' AND e.status<>'SUCCESS')
                  AND (SELECT COUNT(DISTINCT e.effect_kind) FROM order_after_sale_effect e WHERE e.after_sale_id=s.id AND e.status='SUCCESS' AND e.effect_kind IN ('FREEZE','MERCHANT_ADJUSTMENT','POINT_REVERSE'))=3
                  AND (s.user_refund=0 OR EXISTS(SELECT 1 FROM order_after_sale_effect e WHERE e.after_sale_id=s.id AND e.effect_kind='REFUND' AND e.status='SUCCESS'))
                  AND (s.restore_stock=FALSE OR NOT EXISTS(SELECT 1 FROM order_after_sale_item i WHERE i.after_sale_id=s.id
                    AND NOT EXISTS(SELECT 1 FROM order_after_sale_effect e WHERE e.after_sale_id=s.id AND e.effect_kind=CONCAT('STOCK_',i.order_item_id) AND e.status='SUCCESS')))
                  AND (NOT EXISTS(SELECT 1 FROM order_fulfillment f JOIN order_after_sale_account a ON a.order_id=f.order_id JOIN order_charge_snapshot c ON c.order_id=f.order_id
                    WHERE f.order_id=s.order_id AND f.preparation_status='NOT_STARTED' AND a.refunded_packaging_cents=c.packaging_fee*100 AND a.refunded_delivery_cents=c.delivery_fee*100
                      AND NOT EXISTS(SELECT 1 FROM order_item i LEFT JOIN order_after_sale_item_balance b ON b.order_item_id=i.id WHERE i.order_id=f.order_id AND COALESCE(b.refunded_quantity,0)<i.quantity))
                    OR EXISTS(SELECT 1 FROM order_after_sale_effect e WHERE e.order_id=s.order_id AND e.effect_kind='COUPON_RETURN' AND e.status='SUCCESS'))
                """,
                        id)
                == 1;
    }

    FulfillmentResolutionVO.Progress progress(Long id) {
        if (!ready()) return null;
        var rows =
                jdbc.query(
                        """
                SELECT a.active_after_sale_id,
                  (SELECT COALESCE(SUM(i.quantity-COALESCE(b.refunded_quantity,0)),0) FROM order_item i LEFT JOIN order_after_sale_item_balance b ON b.order_item_id=i.id WHERE i.order_id=a.order_id) AS remaining_quantity,
                  c.goods_amount-c.merchant_discount-c.platform_discount-a.refunded_goods_cents/100.0 AS goods_remaining,
                  c.packaging_fee-a.refunded_packaging_cents/100.0 AS packaging_remaining,c.delivery_fee-a.refunded_delivery_cents/100.0 AS delivery_remaining,
                  c.platform_discount-a.refunded_subsidy_cents/100.0 AS subsidy_remaining
                FROM order_after_sale_account a JOIN order_charge_snapshot c ON c.order_id=a.order_id WHERE a.order_id=?
                """,
                        new DataClassRowMapper<>(ProgressRow.class),
                        id);
        if (rows.isEmpty()) return null;
        var row = rows.getFirst();
        var approved =
                jdbc.queryForList(
                        "SELECT id FROM order_after_sale WHERE order_id=? AND status IN ('REFUND_PENDING','REFUND_PROCESSING','REFUNDED','RESOURCE_COMPLETED') ORDER BY id LIMIT 101",
                        Long.class,
                        id);
        boolean resources =
                !approved.isEmpty()
                        && approved.size() <= 100
                        && approved.stream().allMatch(this::settled);
        boolean exact =
                row.remainingQuantity() == 0
                        && row.goodsRemaining().signum() == 0
                        && row.packagingRemaining().signum() == 0
                        && row.deliveryRemaining().signum() == 0
                        && row.subsidyRemaining().signum() == 0;
        boolean consistent =
                count(
                                """
                SELECT COUNT(*) FROM order_item i LEFT JOIN order_after_sale_item_balance b ON b.order_item_id=i.id
                WHERE i.order_id=? AND (COALESCE(b.refunded_quantity,0)<>i.quantity OR i.quantity<>(
                  SELECT COALESCE(SUM(x.quantity),0) FROM order_after_sale_item x JOIN order_after_sale s ON s.id=x.after_sale_id
                  WHERE s.order_id=i.order_id AND x.order_item_id=i.id AND s.status IN ('REFUNDED','RESOURCE_COMPLETED')))
                """,
                                id)
                        == 0;
        boolean totals =
                count(
                                """
                SELECT COUNT(*) FROM order_after_sale_account a WHERE a.order_id=?
                  AND a.refunded_goods_cents=(SELECT COALESCE(SUM(s.goods_refund*100),0) FROM order_after_sale s WHERE s.order_id=a.order_id AND s.status IN ('REFUNDED','RESOURCE_COMPLETED'))
                  AND a.refunded_packaging_cents=(SELECT COALESCE(SUM(s.packaging_refund*100),0) FROM order_after_sale s WHERE s.order_id=a.order_id AND s.status IN ('REFUNDED','RESOURCE_COMPLETED'))
                  AND a.refunded_delivery_cents=(SELECT COALESCE(SUM(s.delivery_refund*100),0) FROM order_after_sale s WHERE s.order_id=a.order_id AND s.status IN ('REFUNDED','RESOURCE_COMPLETED'))
                  AND a.refunded_subsidy_cents=(SELECT COALESCE(SUM(s.platform_subsidy_withdrawal*100),0) FROM order_after_sale s WHERE s.order_id=a.order_id AND s.status IN ('REFUNDED','RESOURCE_COMPLETED'))
                """,
                                id)
                        == 1;
        boolean full =
                exact
                        && resources
                        && consistent
                        && totals
                        && row.activeAfterSaleId() == null
                        && count(
                                        "SELECT COUNT(*) FROM order_fulfillment_after_sale_link l JOIN order_after_sale s ON s.id=l.after_sale_id AND s.order_id=l.order_id WHERE l.order_id=? AND l.target_type='PICKUP_CASE' AND l.target_id=? AND s.status IN ('REFUNDED','RESOURCE_COMPLETED')",
                                        id,
                                        id)
                                > 0
                        && count(
                                        "SELECT COUNT(*) FROM order_settlement_release_authorization WHERE order_id=?",
                                        id)
                                == 0
                        && count(
                                        "SELECT COUNT(*) FROM orders o JOIN order_fulfillment f ON f.order_id=o.id WHERE o.id=? AND o.status='REFUNDED' AND o.completed_time IS NULL AND f.picked_up_time IS NULL",
                                        id)
                                == 1;
        return new FulfillmentResolutionVO.Progress(
                row.activeAfterSaleId(),
                row.remainingQuantity(),
                row.goodsRemaining(),
                row.packagingRemaining(),
                row.deliveryRemaining(),
                row.subsidyRemaining(),
                resources,
                full);
    }

    FulfillmentResolutionVO view(Long id) {
        if (!ready()) return null;
        var links =
                jdbc.query(
                        """
                SELECT l.*,s.after_sale_no,s.status,s.user_refund,s.platform_subsidy_withdrawal,s.resource_completed,s.payment_request_no,s.refund_no,
                  (SELECT COUNT(*) FROM order_after_sale_effect e WHERE e.after_sale_id=s.id AND e.status<>'SUCCESS' AND e.effect_kind<>'NOTIFY') AS pending_effects
                FROM order_fulfillment_after_sale_link l JOIN order_after_sale s ON s.id=l.after_sale_id AND s.order_id=l.order_id WHERE l.order_id=? ORDER BY l.id DESC LIMIT 100
                """,
                        new DataClassRowMapper<>(LinkRow.class),
                        id);
        var compensations =
                jdbc.query(
                        "SELECT * FROM order_fulfillment_compensation WHERE order_id=? ORDER BY id DESC LIMIT 100",
                        new DataClassRowMapper<>(CompensationRow.class),
                        id);
        return new FulfillmentResolutionVO(
                progress(id),
                links.stream().map(FulfillmentResolutionVoMapper.INSTANCE::link).toList(),
                compensations.stream()
                        .map(FulfillmentResolutionVoMapper.INSTANCE::compensation)
                        .toList());
    }

    LocalDateTime now() {
        return LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC)
                .truncatedTo(java.time.temporal.ChronoUnit.MICROS);
    }

    private long count(String sql, Object... args) {
        return jdbc.queryForObject(sql, Long.class, args);
    }

    record ProgressRow(
            Long activeAfterSaleId,
            Long remainingQuantity,
            BigDecimal goodsRemaining,
            BigDecimal packagingRemaining,
            BigDecimal deliveryRemaining,
            BigDecimal subsidyRemaining) {}

    record LinkRow(
            Long id,
            Long orderId,
            String targetType,
            Long targetId,
            Long afterSaleId,
            String source,
            String actorType,
            Long actorId,
            String requestNo,
            String basis,
            LocalDateTime createdAtUtc,
            String afterSaleNo,
            String status,
            BigDecimal userRefund,
            BigDecimal platformSubsidyWithdrawal,
            Boolean resourceCompleted,
            Integer pendingEffects,
            String paymentRequestNo,
            String refundNo) {}

    record CompensationRow(
            Long id,
            Long orderId,
            String targetType,
            Long targetId,
            String requestNo,
            String actorType,
            Long actorId,
            BigDecimal requestedAmount,
            String borneBy,
            String status,
            String basis,
            LocalDateTime createdAtUtc) {}
}
