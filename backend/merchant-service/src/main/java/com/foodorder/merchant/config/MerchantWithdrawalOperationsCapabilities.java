package com.foodorder.merchant.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.HashSet;
import java.util.List;
import java.util.Map;

@Component
@EnableConfigurationProperties(MerchantWithdrawReminderProperties.class)
public class MerchantWithdrawalOperationsCapabilities {
    private final boolean ready;

    public MerchantWithdrawalOperationsCapabilities(
            JdbcTemplate jdbc,
            MerchantWithdrawReconciliationCapabilities reconciliation,
            MerchantWithdrawReminderProperties props) {
        boolean table =
                jdbc.queryForObject(
                                "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE() AND table_name='merchant_withdraw_reminder'",
                                Long.class)
                        == 1;
        long additions =
                jdbc.queryForObject(
                        "SELECT COUNT(*) FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='merchant_fund_ledger' AND column_name IN ('withdraw_id','payout_no')",
                        Long.class);
        if (!table && additions == 0 && !props.enabled()) {
            ready = false;
            return;
        }
        require(
                reconciliation.ready() && table && additions == 2,
                "tables or ledger context columns");
        require(
                new HashSet<>(
                                jdbc.queryForList(
                                        "SELECT column_name FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='merchant_withdraw_reminder'",
                                        String.class))
                        .containsAll(
                                List.of(
                                        "id withdraw_id merchant_id stage basis_type rule_version after_seconds basis_time due_time status row_version processed_time create_time"
                                                .split(" "))),
                "reminder columns");
        var unique =
                jdbc.queryForList(
                        "SELECT GROUP_CONCAT(column_name ORDER BY seq_in_index SEPARATOR ',') FROM information_schema.statistics WHERE table_schema=DATABASE() AND table_name='merchant_withdraw_reminder' AND non_unique=0 GROUP BY index_name",
                        String.class);
        require(
                unique.contains("id") && unique.contains("withdraw_id,stage"),
                "reminder unique keys");
        require(
                jdbc.queryForList(
                                "SELECT GROUP_CONCAT(column_name ORDER BY seq_in_index SEPARATOR ',') FROM information_schema.statistics WHERE table_schema=DATABASE() AND table_name='merchant_withdraw_reminder' GROUP BY index_name",
                                String.class)
                        .contains("status,due_time,id"),
                "bounded reminder scan index");
        Map.of(
                        "merchant_withdraw",
                        List.of("merchant_id,create_time,id", "create_time,id"),
                        "merchant_withdraw_evidence",
                        List.of("withdraw_id,verdict,id"),
                        "merchant_withdraw_reconciliation_evidence",
                        List.of("withdraw_id,verdict,id"))
                .forEach(
                        (tableName, expected) ->
                                require(
                                        jdbc.queryForList(
                                                        "SELECT GROUP_CONCAT(column_name ORDER BY seq_in_index SEPARATOR ',') FROM information_schema.statistics WHERE table_schema=DATABASE() AND table_name=? GROUP BY index_name",
                                                        String.class,
                                                        tableName)
                                                .containsAll(expected),
                                        "V28 queue indexes: " + tableName));
        ready = true;
    }

    private static void require(boolean value, String detail) {
        if (!value)
            throw new IllegalStateException(
                    "Merchant withdrawal V27 migration is incomplete: " + detail);
    }

    public boolean ready() {
        return ready;
    }
}
