package com.foodorder.order.config;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import java.util.List;
import java.util.Map;

/** 完全未迁移且关闭时兼容旧库；部分迁移必须拒绝启动，不能让已纳管订单退回旧规则。 */
@Component
public class FulfillmentPromiseCapabilities {
    private static final Map<String, List<String>> COLUMNS =
            Map.of(
                    "order_fulfillment_agreement",
                            List.of(
                                    "order_id",
                                    "agreement_version",
                                    "merchant_id",
                                    "user_id",
                                    "fulfillment_mode",
                                    "rule_version",
                                    "source_zone",
                                    "max_ready_seconds",
                                    "max_delivery_seconds",
                                    "enrolled_at_utc"),
                    "order_fulfillment_promise",
                            List.of(
                                    "order_id",
                                    "request_no",
                                    "source",
                                    "accepted_by",
                                    "accepted_at_utc",
                                    "promised_ready_at_utc",
                                    "promised_delivery_at_utc"),
                    "order_fulfillment_estimate",
                            List.of(
                                    "order_id",
                                    "estimate_version",
                                    "ready_at_utc",
                                    "delivery_at_utc",
                                    "updated_at_utc"),
                    "order_fulfillment_estimate_change",
                            List.of(
                                    "id",
                                    "order_id",
                                    "request_no",
                                    "estimate_version",
                                    "actor_type",
                                    "actor_id",
                                    "reason",
                                    "previous_ready_at_utc",
                                    "previous_delivery_at_utc",
                                    "ready_at_utc",
                                    "delivery_at_utc",
                                    "created_at_utc"));
    private final boolean ready;

    public FulfillmentPromiseCapabilities(
            JdbcTemplate jdbc, FulfillmentPromiseProperties properties) {
        int found = 0;
        for (var entry : COLUMNS.entrySet()) {
            var columns =
                    jdbc.queryForList(
                            "SELECT column_name FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name=?",
                            String.class,
                            entry.getKey());
            if (columns.isEmpty()) continue;
            found++;
            if (!columns.containsAll(entry.getValue())) throw incomplete();
            var timeColumns =
                    jdbc.queryForList(
                            "SELECT column_name FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name=? AND column_name LIKE '%\\_utc' AND data_type='datetime' AND datetime_precision=6",
                            String.class, entry.getKey());
            if (!timeColumns.containsAll(
                    entry.getValue().stream().filter(column -> column.endsWith("_utc")).toList()))
                throw incomplete();
            var unique =
                    jdbc.queryForList(
                            "SELECT GROUP_CONCAT(column_name ORDER BY seq_in_index) FROM information_schema.statistics WHERE table_schema=DATABASE() AND table_name=? AND non_unique=0 GROUP BY index_name",
                            String.class,
                            entry.getKey());
            if (entry.getKey().endsWith("_change")) {
                if (!unique.containsAll(
                        List.of("id", "order_id,request_no", "order_id,estimate_version")))
                    throw incomplete();
            } else if (!unique.contains("order_id")) throw incomplete();
            var indexes =
                    jdbc.queryForList(
                            "SELECT GROUP_CONCAT(column_name ORDER BY seq_in_index) FROM information_schema.statistics WHERE table_schema=DATABASE() AND table_name=? GROUP BY index_name",
                            String.class,
                            entry.getKey());
            if (entry.getKey().endsWith("_agreement") && !indexes.contains("merchant_id,order_id")
                    || entry.getKey().endsWith("_promise")
                            && !indexes.containsAll(
                                    List.of(
                                            "promised_ready_at_utc,order_id",
                                            "promised_delivery_at_utc,order_id")))
                throw incomplete();
        }
        ready = found == COLUMNS.size();
        if (found != 0 && !ready || properties.enrollmentEnabled() && !ready) throw incomplete();
    }

    private static IllegalStateException incomplete() {
        return new IllegalStateException("Fulfillment promise migration is incomplete");
    }

    public boolean ready() {
        return ready;
    }
}
