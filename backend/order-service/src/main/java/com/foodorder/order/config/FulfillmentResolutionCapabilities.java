package com.foodorder.order.config;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

@Component
public class FulfillmentResolutionCapabilities {
    private final boolean ready;

    public FulfillmentResolutionCapabilities(
            JdbcTemplate jdbc,
            FulfillmentResolutionProperties properties,
            PickupCaseCapabilities pickups,
            AfterSaleCapabilities afterSales) {
        var schema =
                Map.of(
                        "order_fulfillment_after_sale_link",
                        List.of(
                                "id",
                                "order_id",
                                "target_type",
                                "target_id",
                                "after_sale_id",
                                "source",
                                "actor_type",
                                "actor_id",
                                "request_no",
                                "basis",
                                "created_at_utc"),
                        "order_fulfillment_compensation",
                        List.of(
                                "id",
                                "order_id",
                                "target_type",
                                "target_id",
                                "request_no",
                                "actor_type",
                                "actor_id",
                                "requested_amount",
                                "borne_by",
                                "status",
                                "basis",
                                "created_at_utc"),
                        "order_fulfillment_resolution_watch",
                        List.of("order_id", "next_scan_at_utc", "scan_failures"));
        int found = 0;
        for (var table : schema.entrySet()) {
            var columns =
                    jdbc.queryForList(
                            "SELECT column_name FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name=?",
                            String.class,
                            table.getKey());
            if (columns.isEmpty()) continue;
            found++;
            if (!columns.containsAll(table.getValue())) throw incomplete();
            var times =
                    jdbc.queryForList(
                            "SELECT column_name FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name=? AND data_type='datetime' AND datetime_precision=6",
                            String.class,
                            table.getKey());
            if (!times.containsAll(
                    table.getValue().stream().filter(c -> c.endsWith("_utc")).toList()))
                throw incomplete();
            var unique =
                    jdbc.queryForList(
                            "SELECT GROUP_CONCAT(column_name ORDER BY seq_in_index) FROM information_schema.statistics WHERE table_schema=DATABASE() AND table_name=? AND non_unique=0 GROUP BY index_name",
                            String.class,
                            table.getKey());
            String identity =
                    table.getKey().endsWith("_watch")
                            ? "order_id"
                            : table.getKey().endsWith("_link")
                                    ? "order_id,target_type,target_id,after_sale_id"
                                    : "order_id,request_no";
            if (!unique.contains(identity)
                    || !table.getKey().endsWith("_watch") && !unique.contains("id"))
                throw incomplete();
            var indexes =
                    jdbc.queryForList(
                            "SELECT GROUP_CONCAT(column_name ORDER BY seq_in_index) FROM information_schema.statistics WHERE table_schema=DATABASE() AND table_name=? GROUP BY index_name",
                            String.class,
                            table.getKey());
            if (!indexes.contains(
                    table.getKey().endsWith("_watch")
                            ? "next_scan_at_utc,order_id"
                            : "order_id,id")) throw incomplete();
            if (table.getKey().endsWith("_link") && !indexes.contains("after_sale_id,order_id"))
                throw incomplete();
        }
        ready = found == schema.size();
        if (found > 0 && (!ready || !pickups.ready() || !afterSales.ready())
                || !ready && (properties.operationsEnabled() || properties.scanEnabled()))
            throw incomplete();
    }

    public boolean ready() {
        return ready;
    }

    private static IllegalStateException incomplete() {
        return new IllegalStateException("Fulfillment resolution migration is incomplete");
    }
}
