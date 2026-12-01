package com.foodorder.order.config;

import com.foodorder.order.service.impl.PickupCodeCodec;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** 密钥切换时先查未完结订单；关闭新单开关不会豁免旧自提订单所需密钥。 */
@Component
public class PickupKeyRetentionGuard implements ApplicationRunner {
    private final JdbcTemplate jdbc;
    private final PickupCodeCodec codes;
    private final OrderFulfillmentProperties properties;

    public PickupKeyRetentionGuard(
            JdbcTemplate jdbc, PickupCodeCodec codes, OrderFulfillmentProperties properties) {
        this.jdbc = jdbc;
        this.codes = codes;
        this.properties = properties;
    }

    @Override
    public void run(ApplicationArguments arguments) {
        Integer tables =
                jdbc.queryForObject(
                        "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE() AND table_name='order_pickup_credential'",
                        Integer.class);
        if (tables == null || tables == 0) {
            if (properties.enabled()) {
                throw new IllegalStateException(
                        "Fulfillment requires the V7 migration before enabling creation");
            }
            return;
        }
        for (String version :
                jdbc.queryForList(
                        """
                SELECT DISTINCT c.key_version FROM order_pickup_credential c JOIN orders o ON o.id=c.order_id
                WHERE c.consumed_at IS NULL AND o.status NOT IN ('COMPLETED','RECEIVED','CANCELLED','REFUNDED')
                UNION SELECT DISTINCT a.request_key_version FROM order_fulfillment_action a
                WHERE a.request_key_version IS NOT NULL
                """,
                        String.class)) {
            if (!codes.supports(version)) {
                throw new IllegalStateException(
                        "Pickup key version is still required by unfinished orders or replay records");
            }
        }
    }
}
