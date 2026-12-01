package com.foodorder.order.service.impl;

import com.foodorder.common.exception.BusinessException;
import com.foodorder.order.config.OrderOperatingProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import java.time.LocalDateTime;
import java.util.List;

/** 规则快照只随新 D2 创建；停用新建后继续处理已有订单。调用者先锁主订单和履约。 */
@Service
@EnableConfigurationProperties(OrderOperatingProperties.class)
public class OrderOperatingPolicyService {
    private final JdbcTemplate jdbc;
    private final OrderOperatingProperties properties;
    private final boolean ready;

    public OrderOperatingPolicyService(JdbcTemplate jdbc, OrderOperatingProperties properties) {
        this.jdbc = jdbc;
        this.properties = properties;
        Integer count =
                jdbc.queryForObject(
                        "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE() AND table_name='order_operating_policy'",
                        Integer.class);
        ready = count != null && count == 1;
        if (properties.createEnabled() && !ready)
            throw new IllegalStateException("Operating policy migration is incomplete");
    }

    public boolean ready() {
        return ready;
    }

    void initialize(Long orderId) {
        if (!ready || !properties.createEnabled()) throw new BusinessException(409, "新经营规则尚未开放或迁移");
        if (jdbc.update(
                        "INSERT INTO order_operating_policy (order_id,policy_version,after_sale_window_seconds,delivered_confirm_seconds,accept_remind_seconds,accept_timeout_seconds) VALUES (?,'OP-20261003-V1',86400,86400,300,600)",
                        orderId)
                != 1) throw new BusinessException(409, "经营规则快照保存失败");
    }

    boolean enrolled(Long orderId) {
        return ready
                && jdbc.queryForObject(
                                "SELECT COUNT(*) FROM order_operating_policy WHERE order_id=?",
                                Integer.class,
                                orderId)
                        == 1;
    }

    List<Long> acceptCandidates(LocalDateTime now, int limit) {
        if (!ready) return List.of();
        return boundedIds(
                """
                SELECT p.order_id FROM order_operating_policy p JOIN orders o ON o.id=p.order_id
                JOIN order_fulfillment f ON f.order_id=p.order_id
                WHERE o.status='PAID' AND f.preparation_status='NOT_STARTED' AND f.open_issue_count=0
                  AND (o.refund_status IS NULL OR o.refund_status IN ('NONE','REJECTED'))
                  AND NOT EXISTS (SELECT 1 FROM order_after_sale_account a WHERE a.order_id=o.id AND a.active_after_sale_id IS NOT NULL)
                  AND EXISTS (SELECT 1 FROM order_event_outbox e WHERE e.order_id=o.id AND e.event_type='ORDER_PAID'
                    AND e.create_time<=TIMESTAMPADD(SECOND,-p.accept_remind_seconds,?)
                    AND (p.accept_reminded_at IS NULL OR (e.status='SUCCESS' AND e.create_time<=TIMESTAMPADD(SECOND,-p.accept_timeout_seconds,?))))
                ORDER BY p.order_id LIMIT ?
                """,
                now,
                now,
                Math.max(1, Math.min(500, limit)));
    }

    LocalDateTime paidAt(Long orderId) {
        return jdbc.queryForObject(
                "SELECT MIN(create_time) FROM order_event_outbox WHERE order_id=? AND event_type='ORDER_PAID'",
                LocalDateTime.class,
                orderId);
    }

    boolean noticeSucceeded(Long orderId, String type) {
        return ready
                && jdbc.queryForObject(
                                "SELECT COUNT(*) FROM order_event_outbox WHERE order_id=? AND event_type=? AND status='SUCCESS'",
                                Integer.class,
                                orderId,
                                type)
                        > 0;
    }

    boolean remind(Long orderId, LocalDateTime now) {
        return jdbc.update(
                        "UPDATE order_operating_policy SET accept_reminded_at=? WHERE order_id=? AND accept_reminded_at IS NULL",
                        now,
                        orderId)
                == 1;
    }

    List<Long> deliveredCandidates(LocalDateTime now, int limit) {
        if (!ready) return List.of();
        return boundedIds(
                """
                SELECT p.order_id FROM order_operating_policy p JOIN order_fulfillment f ON f.order_id=p.order_id
                JOIN orders o ON o.id=p.order_id WHERE o.status='READY_FOR_RECEIPT' AND f.delivery_status='DELIVERED'
                  AND f.open_issue_count=0 AND f.delivered_time<=TIMESTAMPADD(SECOND,-p.delivered_confirm_seconds,?)
                  AND EXISTS (SELECT 1 FROM order_event_outbox e WHERE e.order_id=p.order_id AND e.event_type='ORDER_DELIVERED' AND e.status='SUCCESS')
                  AND NOT EXISTS (SELECT 1 FROM order_after_sale_account a WHERE a.order_id=o.id AND a.active_after_sale_id IS NOT NULL)
                ORDER BY p.order_id LIMIT ?
                """,
                now,
                Math.max(1, Math.min(500, limit)));
    }

    private List<Long> boundedIds(String sql, Object... args) {
        return jdbc.query(
                sql,
                statement -> {
                    statement.setQueryTimeout(3);
                    for (int i = 0; i < args.length; i++) statement.setObject(i + 1, args[i]);
                },
                new org.springframework.jdbc.core.SingleColumnRowMapper<>(Long.class));
    }
}
