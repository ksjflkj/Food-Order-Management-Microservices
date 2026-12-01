package com.foodorder.order.config;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
public class AfterSaleCapabilities {
    private final boolean ready;
    public AfterSaleCapabilities(JdbcTemplate jdbc, OrderAfterSaleProperties properties) {
        Integer count = jdbc.queryForObject("""
                SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE()
                  AND table_name IN ('order_after_sale_account','order_after_sale_item_balance','order_after_sale',
                    'order_after_sale_item','order_after_sale_action','order_after_sale_effect')
                """,Integer.class);
        ready = count != null && count == 6;
        if (count != null && count != 0 && count != 6 || properties.enabled() && !ready) {
            throw new IllegalStateException("Independent after-sale migration is incomplete");
        }
    }
    public boolean ready() { return ready; }
}
