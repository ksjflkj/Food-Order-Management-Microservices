package com.foodorder.merchant.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
@EnableConfigurationProperties(MerchantSettlementProperties.class)
public class MerchantSettlementCapabilities {
    private final boolean ready;
    private final boolean goodsReady;

    public MerchantSettlementCapabilities(
            JdbcTemplate jdbc, MerchantSettlementProperties properties) {
        Integer count =
                jdbc.queryForObject(
                        """
                SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE() AND table_name IN
                ('merchant_settlement_item','merchant_settlement_hold_source','merchant_receivable_offset',
                 'merchant_fund_checkpoint','merchant_fund_ledger','merchant_statement','merchant_statement_line','merchant_settlement_net_adjustment','merchant_credit_reserve')
                """,
                        Integer.class);
        ready = count != null && count == 9;
        Integer goods =
                jdbc.queryForObject(
                        "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE() AND table_name='merchant_settlement_goods_basis'",
                        Integer.class);
        goodsReady = ready && goods != null && goods == 1;
        if (count != null && count != 0 && count != 9
                || (properties.createEnabled() || properties.statementsEnabled()) && !ready)
            throw new IllegalStateException("Merchant settlement migration is incomplete");
        if (properties.createEnabled() && properties.goodsCommissionEnabled() && !goodsReady)
            throw new IllegalStateException("Goods commission migration is incomplete");
    }

    public boolean ready() {
        return ready;
    }

    public boolean goodsReady() {
        return goodsReady;
    }
}
