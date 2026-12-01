package com.foodorder.order.config;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

@Component
public class PickupCaseCapabilities {
    private final boolean ready;

    public PickupCaseCapabilities(
            JdbcTemplate jdbc,
            PickupCaseProperties properties,
            FulfillmentExceptionCapabilities exceptions) {
        var required =
                Map.of(
                        "order_pickup_policy",
                                "order_id,rule_version,retention_seconds,reminder_seconds,max_reminders,max_contacts,max_retention_seconds,proposal_ttl_seconds,platform_owner_id",
                        "order_pickup_case",
                                "order_id,merchant_id,ready_at_utc,original_deadline_utc,effective_deadline_utc,stage,row_version,merchant_receiver_id,claimed_by,reminder_sequence,next_reminder_at_utc,contact_count,current_proposal_id,food_status,manual_reason,manual_at_utc,closed_reason,closed_at_utc,next_scan_at_utc,scan_failures",
                        "order_pickup_contact",
                                "id,order_id,request_no,actor_type,actor_id,channel,contact_result,contacted_at_utc,conversation_id,message_id,verification_status,verified_at_utc,note,created_at_utc",
                        "order_pickup_proposal",
                                "id,order_id,request_no,proposed_by_type,proposed_by,proposed_deadline_utc,expires_at_utc,status,row_version,reason,created_at_utc,decided_by,decided_at_utc",
                        "order_pickup_event",
                                "id,order_id,request_no,action,actor_type,actor_id,reason,basis,contact_id,proposal_id,verification_status,inspected_at_utc,previous_deadline_utc,new_deadline_utc,created_at_utc");
        int found = 0;
        for (var item : required.entrySet()) {
            var columns =
                    jdbc.queryForList(
                            "SELECT column_name FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name=?",
                            String.class,
                            item.getKey());
            if (columns.isEmpty()) continue;
            found++;
            var fields = Arrays.asList(item.getValue().split(","));
            if (!columns.containsAll(fields)) throw incomplete();
            var times =
                    jdbc.queryForList(
                            "SELECT column_name FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name=? AND data_type='datetime' AND datetime_precision=6",
                            String.class,
                            item.getKey());
            if (!times.containsAll(fields.stream().filter(c -> c.endsWith("_utc")).toList()))
                throw incomplete();
            var unique =
                    jdbc.queryForList(
                            "SELECT GROUP_CONCAT(column_name ORDER BY seq_in_index) FROM information_schema.statistics WHERE table_schema=DATABASE() AND table_name=? AND non_unique=0 GROUP BY index_name",
                            String.class,
                            item.getKey());
            boolean parent = item.getKey().endsWith("_case") || item.getKey().endsWith("_policy");
            if (!unique.contains(parent ? "order_id" : "id")
                    || !parent && !unique.contains("order_id,request_no")) throw incomplete();
            var indexes =
                    jdbc.queryForList(
                            "SELECT GROUP_CONCAT(column_name ORDER BY seq_in_index) FROM information_schema.statistics WHERE table_schema=DATABASE() AND table_name=? GROUP BY index_name",
                            String.class,
                            item.getKey());
            if (!parent && !indexes.contains("order_id,id")
                    || item.getKey().endsWith("_case")
                            && !indexes.containsAll(
                                    List.of(
                                            "next_scan_at_utc,order_id",
                                            "merchant_id,stage,effective_deadline_utc,order_id")))
                throw incomplete();
        }
        ready = found == required.size();
        if (found > 0 && (!ready || !exceptions.ready())
                || !ready && (properties.enrollmentEnabled() || properties.scanEnabled()))
            throw incomplete();
    }

    public boolean ready() {
        return ready;
    }

    private static IllegalStateException incomplete() {
        return new IllegalStateException("Pickup case migration is incomplete");
    }
}
