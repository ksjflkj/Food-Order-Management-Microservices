package com.foodorder.order.config;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import java.util.List;

@Component
public class AfterSaleHandlingCapabilities {
    private final boolean ready;

    public AfterSaleHandlingCapabilities(
            JdbcTemplate jdbc, AfterSaleHandlingProperties properties) {
        var tables =
                jdbc.queryForList(
                        "SELECT table_name FROM information_schema.tables WHERE table_schema=DATABASE() AND table_name IN ('order_after_sale_handling','order_after_sale_handling_notice')",
                        String.class);
        ready = tables.size() == 2;
        if (!tables.isEmpty() && !ready
                || !ready
                        && (properties.enrollmentEnabled()
                                || properties.historicalAdoptionEnabled()
                                || properties.autoEscalationEnabled()
                                || properties.workbenchEnabled()))
            throw new IllegalStateException("After-sale handling migration is incomplete");
        if (ready) {
            requireUnique(jdbc, "order_after_sale_handling", List.of("after_sale_id"));
            requireUnique(jdbc, "order_after_sale_handling_notice", List.of("id"));
            requireUnique(jdbc, "order_after_sale_handling_notice", List.of("business_key"));
            requireUnique(
                    jdbc,
                    "order_after_sale_handling_notice",
                    List.of("after_sale_id", "phase", "receiver_type", "receiver_id"));
            for (String table : tables) {
                var columns =
                        jdbc.queryForList(
                                "SELECT column_name FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name=?",
                                String.class,
                                table);
                var required =
                        table.endsWith("notice")
                                ? List.of(
                                        "id",
                                        "after_sale_id",
                                        "order_id",
                                        "phase",
                                        "receiver_type",
                                        "receiver_id",
                                        "merchant_id",
                                        "business_key",
                                        "payload_json",
                                        "status",
                                        "claim_token",
                                        "claim_until",
                                        "confirmed_at",
                                        "retry_count",
                                        "next_retry_time",
                                        "last_error")
                                : List.of(
                                        "order_id",
                                        "handling_version",
                                        "rule_version",
                                        "accepted_time",
                                        "application_window_start",
                                        "merchant_remind_at",
                                        "merchant_reply_due_at",
                                        "arbitration_seconds",
                                        "platform_reminder_seconds",
                                        "rejected_time",
                                        "rejection_notified_at",
                                        "arbitration_due_at",
                                        "platform_entered_at",
                                        "platform_remind_at",
                                        "claimed_by",
                                        "claimed_at",
                                        "escalation_reason",
                                        "adopted_at",
                                        "adoption_source",
                                        "support_url");
                if (!columns.containsAll(required))
                    throw new IllegalStateException("After-sale handling columns are incomplete");
            }
        }
    }

    private static void requireUnique(JdbcTemplate jdbc, String table, List<String> columns) {
        var indexes =
                jdbc.queryForList(
                        "SELECT GROUP_CONCAT(column_name ORDER BY seq_in_index) FROM information_schema.statistics WHERE table_schema=DATABASE() AND table_name=? AND non_unique=0 GROUP BY index_name",
                        String.class,
                        table);
        if (!indexes.contains(String.join(",", columns)))
            throw new IllegalStateException("After-sale handling uniqueness is incomplete");
    }

    public boolean ready() {
        return ready;
    }
}
