package com.foodorder.merchant.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
@EnableConfigurationProperties(MerchantPayoutProperties.class)
public class MerchantPayoutCapabilities {
    private final boolean ready;

    public MerchantPayoutCapabilities(
            JdbcTemplate jdbc,
            MerchantWithdrawalCapabilities withdrawal,
            MerchantPayoutProperties properties) {
        List<String> found =
                jdbc.queryForList(
                        """
                SELECT CONCAT(table_name,'.',column_name) FROM information_schema.columns WHERE table_schema=DATABASE()
                  AND ((table_name='merchant_withdraw_payout' AND column_name IN ('channel','payer_account_ref'))
                   OR (table_name='merchant_withdraw_evidence' AND column_name IN ('channel_result','row_version')))
                """,
                        String.class);
        ready = withdrawal.ready() && found.size() == 4;
        if (!found.isEmpty() && !ready || properties.startEnabled() && !ready)
            throw new IllegalStateException("Merchant payout V24 migration is incomplete");
    }

    public boolean ready() {
        return ready;
    }
}
