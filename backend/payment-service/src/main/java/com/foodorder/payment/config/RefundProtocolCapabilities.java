package com.foodorder.payment.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** 迁移事实控制协议恢复；关闭创建开关不能关闭已有退款的回查和通知。 */
@Component
public class RefundProtocolCapabilities {
    private final boolean ready;

    public RefundProtocolCapabilities(
            JdbcTemplate jdbc,
            @Value("${foodorder.payment.refund-v2-enabled:false}") boolean expected) {
        Integer tables =
                jdbc.queryForObject(
                        """
                SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE()
                  AND table_name IN ('payment_refund_budget','payment_refund_protocol')
                """,
                        Integer.class);
        ready = tables != null && tables == 2;
        if (tables != null && tables != 0 && tables != 2 || expected && !ready) {
            throw new IllegalStateException("V2 refund migration is incomplete");
        }
        if (ready) {
            Integer guards =
                    jdbc.queryForObject(
                            """
                    SELECT COUNT(*) FROM information_schema.statistics WHERE table_schema=DATABASE()
                      AND ((table_name='payment_refund' AND index_name='uk_legacy_refund_order' AND non_unique=0)
                        OR (table_name='payment_order' AND index_name='uk_order_id' AND non_unique=0))
                    """,
                            Integer.class);
            Integer old =
                    jdbc.queryForObject(
                            """
                    SELECT COUNT(*) FROM information_schema.statistics WHERE table_schema=DATABASE()
                      AND table_name='payment_refund' AND index_name='uk_order_id'
                    """,
                            Integer.class);
            if (guards == null || guards != 2 || old == null || old != 0) {
                throw new IllegalStateException("V2 refund uniqueness cutover is incomplete");
            }
        }
    }

    public boolean ready() {
        return ready;
    }
}
