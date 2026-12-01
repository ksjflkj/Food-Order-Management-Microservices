package com.foodorder.merchant.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

@Component
@EnableConfigurationProperties(MerchantWithdrawReconciliationProperties.class)
public class MerchantWithdrawReconciliationCapabilities {
    private final boolean ready;
    private final String serverUuid;
    private final JdbcTemplate jdbc;
    private static final Map<String, String> COLUMNS =
            Map.of(
                    "merchant_withdraw_reconciliation",
                            "withdraw_id merchant_id row_version original_status original_protocol case_owner_id original_digest source_snapshot conclusion accepted_identity reclassified reclassify_key batch_ref backup_restore_ref target_server_uuid create_time update_time",
                    "merchant_withdraw_reconciliation_evidence",
                            "id withdraw_id evidence_type exception_id row_version expected_account_version expected_payout_version claim channel_result channel payer_account_ref channel_transaction_no amount_cents currency recipient_digest paid_time confirmed_no_unresolved_payment source_ref registered_by verified_by verdict verdict_reason create_time verified_time",
                    "merchant_withdraw_payment_acceptance",
                            "accepted_identity withdraw_id source_type evidence_id accepted_by accepted_time");

    public MerchantWithdrawReconciliationCapabilities(
            JdbcTemplate jdbc,
            MerchantPayoutCapabilities payout,
            MerchantWithdrawReconciliationProperties props) {
        this.jdbc = jdbc;
        serverUuid = jdbc.queryForObject("SELECT @@server_uuid", String.class);
        Set<String> tables =
                new HashSet<>(
                        jdbc.queryForList(
                                "SELECT table_name FROM information_schema.tables WHERE table_schema=DATABASE()",
                                String.class));
        List<String> additions =
                jdbc.queryForList(
                        """
                SELECT column_name FROM information_schema.columns WHERE table_schema=DATABASE() AND
                ((table_name='merchant_withdraw_protocol' AND column_name IN ('origin_type','historical_apply_record_id','historical_success_record_id','historical_success_ledger_id','adopted_by','adopted_time'))
                 OR (table_name='merchant_withdraw_account_restriction' AND column_name IN ('row_version','manual_hold','manual_reason')))
                """,
                        String.class);
        long count = COLUMNS.keySet().stream().filter(tables::contains).count();
        long exceptionSource =
                jdbc.queryForObject(
                        "SELECT COUNT(*) FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='merchant_withdraw_exception' AND column_name='evidence_source'",
                        Long.class);
        boolean enabled =
                props.caseEnabled() || props.adoptPendingEnabled() || props.reclassifyEnabled();
        if (count == 0 && additions.isEmpty() && exceptionSource == 0 && !enabled) {
            ready = false;
            return;
        }
        require(
                payout.ready() && count == 3 && additions.size() == 9,
                "tables or extension columns");
        COLUMNS.forEach(
                (table, expected) ->
                        require(
                                new HashSet<>(
                                                jdbc.queryForList(
                                                        "SELECT column_name FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name=?",
                                                        String.class,
                                                        table))
                                        .containsAll(List.of(expected.split(" "))),
                                table + " columns"));
        unique(jdbc, "merchant_withdraw_reconciliation", "withdraw_id");
        unique(jdbc, "merchant_withdraw_reconciliation", "reclassify_key");
        unique(jdbc, "merchant_withdraw_reconciliation_evidence", "id");
        unique(jdbc, "merchant_withdraw_payment_acceptance", "accepted_identity");
        require(exceptionSource == 1, "V26 exception evidence source");
        Long conflicts =
                jdbc.queryForObject(
                        """
                SELECT COUNT(*) FROM merchant_withdraw_evidence e LEFT JOIN merchant_withdraw_payment_acceptance p ON p.accepted_identity=e.accepted_identity
                WHERE e.accepted_identity IS NOT NULL AND e.verdict='ACCEPTED' AND e.claim='SUCCESS'
                  AND (p.accepted_identity IS NULL OR p.withdraw_id<>e.withdraw_id OR p.source_type<>'PAYOUT' OR p.evidence_id<>e.id)
                """,
                        Long.class);
        require(conflicts != null && conflicts == 0, "accepted payment backfill");
        require(!enabled || serverUuid.equals(props.targetServerUuid()), "target server UUID");
        ready = true;
    }

    private static void unique(JdbcTemplate jdbc, String table, String columns) {
        require(
                jdbc.queryForList(
                                "SELECT GROUP_CONCAT(column_name ORDER BY seq_in_index SEPARATOR ',') FROM information_schema.statistics WHERE table_schema=DATABASE() AND table_name=? AND non_unique=0 GROUP BY index_name",
                                String.class,
                                table)
                        .contains(columns),
                table + " unique " + columns);
    }

    private static void require(boolean value, String detail) {
        if (!value)
            throw new IllegalStateException(
                    "Merchant reconciliation V25 migration is incomplete: " + detail);
    }

    public boolean ready() {
        return ready;
    }

    public String serverUuid() {
        return serverUuid;
    }

    /** 原核账身份不可回填。恢复后的服务只读取部署工具已核验并追加的接管链；无权限或无记录时拒绝。 */
    public boolean acceptsOriginalServer(String original) {
        return restoredFrom(jdbc, serverUuid, original);
    }

    static boolean restoredFrom(JdbcTemplate jdbc, String current, String original) {
        if (Objects.equals(current, original)) return true;
        if (!uuid(current) || !uuid(original)) return false;
        Set<String> seen = new HashSet<>();
        try {
            for (int depth = 0; depth < 32 && seen.add(current); depth++) {
                var rows =
                        jdbc.queryForList(
                                """
                        SELECT source_server_uuid,ledger_server_uuid,ledger_sha256,backup_sha256,evidence_sha256,
                               snapshot_sha256,plan_sha256,operator,reason
                        FROM foodorder_migration_control.migration_restore_adoption WHERE target_server_uuid=? LIMIT 2
                        """,
                                current);
                if (rows.size() != 1) return false;
                var row = rows.getFirst();
                String source = Objects.toString(row.get("source_server_uuid"), "");
                if (!uuid(source)
                        || source.equals(current)
                        || !uuid(Objects.toString(row.get("ledger_server_uuid"), ""))) return false;
                for (String key :
                        List.of(
                                "ledger_sha256",
                                "backup_sha256",
                                "evidence_sha256",
                                "snapshot_sha256",
                                "plan_sha256"))
                    if (!Objects.toString(row.get(key), "").matches("[0-9a-f]{64}")) return false;
                if (Objects.toString(row.get("operator"), "").isBlank()
                        || Objects.toString(row.get("reason"), "").isBlank()) return false;
                if (source.equals(original)) return true;
                current = source;
            }
        } catch (DataAccessException unavailable) {
            return false;
        }
        return false;
    }

    private static boolean uuid(String value) {
        return value != null
                && value.matches(
                        "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}");
    }
}
