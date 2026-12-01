package com.foodorder.product.config;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
public class PartialStockCapabilities {
    private final boolean ready;

    public PartialStockCapabilities(JdbcTemplate jdbc) {
        Integer count =
                jdbc.queryForObject(
                        "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE() AND table_name='stock_after_sale_restore'",
                        Integer.class);
        ready = count != null && count == 1;
    }

    public boolean ready() {
        return ready;
    }
}
