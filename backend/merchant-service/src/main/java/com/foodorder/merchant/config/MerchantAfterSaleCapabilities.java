package com.foodorder.merchant.config;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
public class MerchantAfterSaleCapabilities {
    private final boolean ready;
    public MerchantAfterSaleCapabilities(JdbcTemplate jdbc) {
        Integer count = jdbc.queryForObject("""
                SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE()
                  AND table_name IN ('merchant_after_sale_account','merchant_order_income',
                    'merchant_settlement_hold','merchant_settlement_adjustment','merchant_receivable')
                """, Integer.class);
        ready = count != null && count == 5;
        if (count != null && count != 0 && count != 5) {
            throw new IllegalStateException("Merchant after-sale migration is incomplete");
        }
    }
    public boolean ready() { return ready; }
}
