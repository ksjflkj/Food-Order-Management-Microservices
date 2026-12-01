package com.foodorder.merchant.service.impl;

import com.foodorder.merchant.config.MerchantWithdrawReconciliationCapabilities;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.Objects;

/** V25 全局付款身份，历史人工核账与 V2 付款共同占用。调用方持有账户锁与业务事务。 */
@Service
public class MerchantWithdrawPaymentRegistry {
    private final JdbcTemplate jdbc;
    private final boolean ready;

    public MerchantWithdrawPaymentRegistry(
            JdbcTemplate jdbc, MerchantWithdrawReconciliationCapabilities capabilities) {
        this.jdbc = jdbc;
        ready = capabilities.ready();
    }

    public boolean ready() {
        return ready;
    }

    public enum Reservation {
        INSERTED,
        CORROBORATED,
        CONFLICT
    }

    public Reservation reserve(
            String identity, Long withdrawId, String source, Long evidenceId, Long actor) {
        if (!ready) throw new IllegalStateException("Payment registry V25 unavailable");
        try {
            jdbc.update(
                    "INSERT INTO merchant_withdraw_payment_acceptance(accepted_identity,withdraw_id,source_type,evidence_id,accepted_by,accepted_time) VALUES(?,?,?,?,?,UTC_TIMESTAMP(6))",
                    identity,
                    withdrawId,
                    source,
                    evidenceId,
                    actor);
            return Reservation.INSERTED;
        } catch (org.springframework.dao.DuplicateKeyException ex) {
            var previous =
                    jdbc.queryForMap(
                            "SELECT withdraw_id,source_type,evidence_id FROM merchant_withdraw_payment_acceptance WHERE accepted_identity=?",
                            identity);
            boolean same =
                    Objects.equals(((Number) previous.get("withdraw_id")).longValue(), withdrawId)
                            && source.equals(previous.get("source_type"))
                            && (source.equals("HISTORY")
                                    || Objects.equals(
                                            ((Number) previous.get("evidence_id")).longValue(),
                                            evidenceId));
            return same ? Reservation.CORROBORATED : Reservation.CONFLICT;
        }
    }

    void undoInserted(String identity, Long withdrawId, String source, Long evidenceId) {
        jdbc.update(
                "DELETE FROM merchant_withdraw_payment_acceptance WHERE accepted_identity=? AND withdraw_id=? AND source_type=? AND evidence_id=?",
                identity,
                withdrawId,
                source,
                evidenceId);
    }

    void restrict(Long merchantId, Long actor, String reason, boolean manual) {
        if (!ready) throw new IllegalStateException("Restriction V25 unavailable");
        jdbc.update(
                """
                INSERT INTO merchant_withdraw_account_restriction(merchant_id,restricted,actor_id,reason,row_version,manual_hold,manual_reason,update_time)
                VALUES(?,true,?,?,1,?,?,UTC_TIMESTAMP(6)) ON DUPLICATE KEY UPDATE restricted=true,actor_id=?,reason=?,row_version=row_version+1,
                  manual_hold=IF(?,true,manual_hold),manual_reason=IF(?,?,manual_reason),update_time=UTC_TIMESTAMP(6)
                """,
                merchantId,
                actor,
                reason,
                manual,
                manual ? reason : null,
                actor,
                reason,
                manual,
                manual,
                reason);
    }
}
