package com.foodorder.merchant.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 无迁移兼容 V1；出现部分迁移或关键字段/唯一键丢失时启动失败。 */
@Component
@EnableConfigurationProperties(MerchantWithdrawalProperties.class)
public class MerchantWithdrawalCapabilities {
    private static final Map<String, String> COLUMNS =
            Map.of(
                    "merchant_withdraw_protocol",
                            "withdraw_id merchant_id protocol_version row_version original_cents hold_cents apply_actor_id apply_digest rule_snapshot review_actor_id review_time review_reason create_time update_time",
                    "merchant_withdraw_payout",
                            "id withdraw_id merchant_id payout_no status row_version handler_id started_time unknown_since unknown_reason confirmed_by confirmed_time paid_time hold_outcome offset_cents reserved_cents status_since create_time update_time",
                    "merchant_withdraw_action",
                            "id withdraw_id request_no request_digest actor_id action_type before_version after_version reason evidence_id result_json create_time",
                    "merchant_withdraw_evidence",
                            "id withdraw_id payout_no claim channel payer_account_ref channel_transaction_no amount_cents currency recipient_digest paid_time source_ref registered_by verified_by verdict verdict_reason accepted_identity create_time verified_time",
                    "merchant_withdraw_exception",
                            "id withdraw_id evidence_id actor_id reason status create_time",
                    "merchant_withdraw_account_restriction",
                            "merchant_id restricted actor_id reason update_time");
    private final boolean ready;

    public MerchantWithdrawalCapabilities(
            JdbcTemplate jdbc, MerchantWithdrawalProperties properties) {
        Set<String> tables =
                new HashSet<>(
                        jdbc.queryForList(
                                "SELECT table_name FROM information_schema.tables WHERE table_schema=DATABASE()",
                                String.class));
        long count = COLUMNS.keySet().stream().filter(tables::contains).count();
        if (count == 0 && !properties.createEnabled() && properties.merchantIds().isEmpty()) {
            ready = false;
            return;
        }
        require(count == COLUMNS.size(), "tables");
        COLUMNS.forEach(
                (table, expected) -> {
                    Set<String> columns =
                            new HashSet<>(
                                    jdbc.queryForList(
                                            "SELECT column_name FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name=?",
                                            String.class,
                                            table));
                    require(columns.containsAll(List.of(expected.split(" "))), table + " columns");
                });
        unique(jdbc, "merchant_withdraw_protocol", "withdraw_id");
        unique(jdbc, "merchant_withdraw_payout", "withdraw_id");
        unique(jdbc, "merchant_withdraw_payout", "payout_no");
        unique(jdbc, "merchant_withdraw_action", "request_no");
        unique(jdbc, "merchant_withdraw_evidence", "accepted_identity");
        unique(jdbc, "merchant_withdraw_account_restriction", "merchant_id");
        unique(jdbc, "merchant_withdraw", "merchant_id,request_no");
        unique(jdbc, "merchant_settlement_record", "request_no");
        unique(jdbc, "merchant_notification_outbox", "request_no");
        ready = true;
    }

    private static void unique(JdbcTemplate jdbc, String table, String columns) {
        List<String> keys =
                jdbc.queryForList(
                        """
                SELECT GROUP_CONCAT(column_name ORDER BY seq_in_index SEPARATOR ',')
                FROM information_schema.statistics WHERE table_schema=DATABASE() AND table_name=? AND non_unique=0
                GROUP BY index_name
                """,
                        String.class,
                        table);
        require(keys.contains(columns), table + " unique " + columns);
    }

    private static void require(boolean condition, String detail) {
        if (!condition)
            throw new IllegalStateException(
                    "Merchant withdrawal migration is incomplete: " + detail);
    }

    public boolean ready() {
        return ready;
    }
}
