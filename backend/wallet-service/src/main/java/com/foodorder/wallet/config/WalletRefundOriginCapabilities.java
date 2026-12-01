package com.foodorder.wallet.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
public class WalletRefundOriginCapabilities {
    private final boolean ready;
    public WalletRefundOriginCapabilities(JdbcTemplate jdbc,
            @Value("${foodorder.wallet.refund-origin-enabled:false}") boolean expected) {
        Integer count = jdbc.queryForObject("""
                SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE() AND table_name='wallet_refund_origin'
                """,Integer.class);
        ready = count != null && count == 1;
        if (expected && !ready) throw new IllegalStateException("Wallet original debit refund migration is missing");
    }
    public boolean ready() { return ready; }
}
