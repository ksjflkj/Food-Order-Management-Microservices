package com.foodorder.order.config;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import java.util.List;
import java.util.Map;

@Component
public class FulfillmentExceptionCapabilities {
    private final boolean ready;
    private final boolean releaseReady;

    public FulfillmentExceptionCapabilities(
            JdbcTemplate jdbc, FulfillmentExceptionProperties properties) {
        var required =
                Map.of(
                        "order_fulfillment_delay_policy",
                                List.of(
                                        "order_id",
                                        "rule_version",
                                        "reminder_seconds",
                                        "followup_seconds",
                                        "max_reminders",
                                        "platform_owner_id",
                                        "merchant_receiver_id",
                                        "next_scan_at_utc",
                                        "scan_failures",
                                        "actual_ready_at_utc",
                                        "actual_delivered_at_utc"),
                        "order_fulfillment_delay",
                                List.of(
                                        "id",
                                        "order_id",
                                        "phase",
                                        "promise_request_no",
                                        "original_due_at_utc",
                                        "detected_at_utc",
                                        "ended_at_utc",
                                        "tracking_status",
                                        "handling_status",
                                        "row_version",
                                        "claimed_by",
                                        "responsible_id",
                                        "next_followup_at_utc",
                                        "reminder_sequence",
                                        "next_reminder_at_utc",
                                        "escalated_at_utc",
                                        "last_note"),
                        "order_fulfillment_issue_handling",
                                List.of(
                                        "issue_id",
                                        "order_id",
                                        "issue_type",
                                        "related_delay_id",
                                        "row_version",
                                        "handling_status",
                                        "claimed_by",
                                        "next_followup_at_utc",
                                        "result_code",
                                        "liability_type",
                                        "responsibility_basis"),
                        "order_fulfillment_followup",
                                List.of(
                                        "id",
                                        "order_id",
                                        "target_type",
                                        "target_id",
                                        "request_no",
                                        "action",
                                        "actor_type",
                                        "actor_id",
                                        "reason",
                                        "next_followup_at_utc",
                                        "created_at_utc"),
                        "order_fulfillment_notice",
                                List.of(
                                        "id",
                                        "order_id",
                                        "target_type",
                                        "target_id",
                                        "phase",
                                        "sequence_no",
                                        "receiver_type",
                                        "receiver_id",
                                        "merchant_id",
                                        "business_key",
                                        "payload_json",
                                        "status",
                                        "claim_token",
                                        "claim_until_utc",
                                        "retry_count",
                                        "next_retry_at_utc",
                                        "created_at_utc",
                                        "persisted_at_utc",
                                        "last_error"));
        int found = 0;
        for (var item : required.entrySet()) {
            var columns =
                    jdbc.queryForList(
                            "SELECT column_name FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name=?",
                            String.class,
                            item.getKey());
            if (columns.isEmpty()) continue;
            found++;
            if (!columns.containsAll(item.getValue())) throw incomplete();
            var times =
                    jdbc.queryForList(
                            "SELECT column_name FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name=? AND data_type='datetime' AND datetime_precision=6",
                            String.class,
                            item.getKey());
            if (!times.containsAll(
                    item.getValue().stream().filter(c -> c.endsWith("_utc")).toList()))
                throw incomplete();
            var unique =
                    jdbc.queryForList(
                            "SELECT GROUP_CONCAT(column_name ORDER BY seq_in_index) FROM information_schema.statistics WHERE table_schema=DATABASE() AND table_name=? AND non_unique=0 GROUP BY index_name",
                            String.class,
                            item.getKey());
            String identity =
                    switch (item.getKey()) {
                        case "order_fulfillment_delay_policy" -> "order_id";
                        case "order_fulfillment_delay" -> "order_id,phase,promise_request_no";
                        case "order_fulfillment_issue_handling" -> "issue_id";
                        case "order_fulfillment_followup" -> "order_id,request_no";
                        default -> "business_key";
                    };
            if (!unique.contains(identity)) throw incomplete();
            if (!item.getKey().endsWith("_policy")
                    && !item.getKey().endsWith("_handling")
                    && !unique.contains("id")) throw incomplete();
            if (item.getKey().endsWith("_notice")
                    && !unique.contains(
                            "order_id,target_type,target_id,phase,sequence_no,receiver_type,receiver_id"))
                throw incomplete();
            var indexes =
                    jdbc.queryForList(
                            "SELECT GROUP_CONCAT(column_name ORDER BY seq_in_index) FROM information_schema.statistics WHERE table_schema=DATABASE() AND table_name=? GROUP BY index_name",
                            String.class,
                            item.getKey());
            var scanning =
                    switch (item.getKey()) {
                        case "order_fulfillment_delay_policy" ->
                                List.of("next_scan_at_utc,order_id");
                        case "order_fulfillment_delay" ->
                                List.of("handling_status,next_followup_at_utc,id");
                        case "order_fulfillment_issue_handling" ->
                                List.of(
                                        "order_id,issue_id",
                                        "handling_status,next_followup_at_utc,issue_id");
                        case "order_fulfillment_followup" ->
                                List.of("order_id,target_type,target_id,id");
                        default ->
                                List.of("status,next_retry_at_utc,id", "status,claim_until_utc,id");
                    };
            if (!indexes.containsAll(scanning)) throw incomplete();
        }
        ready = found == required.size();
        releaseReady =
                jdbc.queryForObject(
                                "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE() AND table_name='order_settlement_release_authorization'",
                                Integer.class)
                        == 1;
        if (found > 0 && !ready
                || !ready
                        && (properties.enrollmentEnabled()
                                || properties.scanEnabled()
                                || properties.dispatchEnabled()
                                || properties.workbenchEnabled())
                || ready && !releaseReady) throw incomplete();
    }

    private static IllegalStateException incomplete() {
        return new IllegalStateException("Fulfillment exception migration is incomplete");
    }

    public boolean ready() {
        return ready;
    }

    public boolean releaseReady() {
        return releaseReady;
    }
}
