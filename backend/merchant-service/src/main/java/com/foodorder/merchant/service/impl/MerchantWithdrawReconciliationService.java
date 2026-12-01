package com.foodorder.merchant.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.foodorder.common.exception.BusinessException;
import com.foodorder.merchant.config.MerchantPayoutProperties;
import com.foodorder.merchant.config.MerchantWithdrawReconciliationCapabilities;
import com.foodorder.merchant.config.MerchantWithdrawReconciliationProperties;
import com.foodorder.merchant.dto.MerchantWithdrawReconciliationDTO;
import com.foodorder.merchant.entity.MerchantSettlementRecord;
import com.foodorder.merchant.entity.MerchantWithdraw;
import com.foodorder.merchant.mapper.MerchantAccountMapper;
import com.foodorder.merchant.mapper.MerchantSettlementRecordMapper;
import com.foodorder.merchant.vo.MerchantPayoutRecipientVO;
import com.foodorder.merchant.vo.MerchantWithdrawReconciliationVO;
import com.foodorder.merchant.vo.MerchantWithdrawReviewResult;
import com.foodorder.merchant.vo.MerchantWithdrawVO;
import org.springframework.jdbc.core.BeanPropertyRowMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/** 逐单历史核账。业务清单是显式门禁，不扫描或自动修正经营数据。 */
@Service
public class MerchantWithdrawReconciliationService {
    private final JdbcTemplate jdbc;
    private final MerchantWithdrawalCoordinator withdrawals;
    private final MerchantWithdrawPaymentRegistry registry;
    private final MerchantFundLedgerService ledger;
    private final MerchantAccountMapper accounts;
    private final MerchantSettlementRecordMapper records;
    private final MerchantWithdrawReconciliationProperties properties;
    private final MerchantPayoutProperties payoutProperties;
    private final MerchantWithdrawReconciliationCapabilities capabilities;
    private final TransactionTemplate tx, reads;
    private final ObjectMapper json =
            new ObjectMapper().configure(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS, true);

    public MerchantWithdrawReconciliationService(
            JdbcTemplate jdbc,
            MerchantWithdrawalCoordinator withdrawals,
            MerchantWithdrawPaymentRegistry registry,
            MerchantFundLedgerService ledger,
            MerchantAccountMapper accounts,
            MerchantSettlementRecordMapper records,
            MerchantWithdrawReconciliationProperties properties,
            MerchantPayoutProperties payoutProperties,
            MerchantWithdrawReconciliationCapabilities capabilities,
            PlatformTransactionManager manager) {
        this.jdbc = jdbc;
        this.withdrawals = withdrawals;
        this.registry = registry;
        this.ledger = ledger;
        this.accounts = accounts;
        this.records = records;
        this.properties = properties;
        this.payoutProperties = payoutProperties;
        this.capabilities = capabilities;
        tx = new TransactionTemplate(manager);
        tx.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        reads = new TransactionTemplate(manager);
        reads.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
        reads.setReadOnly(true);
    }

    public MerchantWithdrawReviewResult act(
            Long actor, Long id, String action, MerchantWithdrawReconciliationDTO dto) {
        require(
                Set.of("adopt-pending", "reclassify-unpaid", "restrict-account").contains(action),
                "不支持的核账动作");
        return tx.execute(
                t -> {
                    Context c = lock(actor, id);
                    String digest = digest(c, actor, action, dto, null);
                    var replay = withdrawals.replay(dto.getRequestNo().trim(), digest);
                    if (replay != null) return replay;
                    gate(c, dto);
                    expected(c, dto);
                    ensureCase(c, actor);
                    switch (action) {
                        case "adopt-pending" -> {
                            require(properties.adoptPendingEnabled(), "历史待审核纳管入口关闭");
                            require(
                                    c.protocol == null && c.row.getStatus().equals("PENDING"),
                                    "仅原待审核申请可纳管，不重复冻结");
                            sources(c, dto, false);
                            withdrawals.requireLedger();
                            balanced(c);
                            require(c.source.success == null, "原待审核申请存在成功流水，须先核查");
                            withdrawals.adoptProtocol(
                                    c.row,
                                    actor,
                                    "LEGACY_PENDING",
                                    sourceId(c.source.apply),
                                    null,
                                    null,
                                    false);
                            c.protocol = withdrawals.protocol(id);
                        }
                        case "reclassify-unpaid" -> {
                            require(properties.reclassifyEnabled(), "历史未付款重分类入口关闭");
                            require(
                                    c.protocol == null
                                            && c.row.getStatus().equals("APPROVED")
                                            && !Boolean.TRUE.equals(c.r.get("reclassified")),
                                    "原历史已通过记录不能重复调整");
                            require(
                                    "NOT_PAID".equals(c.r.get("conclusion")),
                                    "必须先由独立管理员核实原出款确定未付款");
                            require(openExceptions(id) == 0, "原提现存在未解决异常，不能重分类");
                            require(!hasPendingHistoricalEvidence(id), "原提现仍有待复核历史付款依据，不能重分类");
                            sources(c, dto, true);
                            withdrawals.requireLedger();
                            balanced(c);
                            if (c.source.successLedger == null)
                                require(
                                        Boolean.TRUE.equals(dto.getAllowPreJournalSource()),
                                        "原记录早于七池账本，必须明确采用已核验原资金流水与账户来源基线");
                            ledger.opening(c.row.getMerchantId());
                            require(
                                    jdbc.update(
                                                    "UPDATE merchant_account SET withdrawn_amount=withdrawn_amount-?,pending_balance=pending_balance+?,update_time=NOW() WHERE merchant_id=? AND withdrawn_amount>=?",
                                                    c.row.getAmount(),
                                                    c.row.getAmount(),
                                                    c.row.getMerchantId(),
                                                    c.row.getAmount())
                                            == 1,
                                    "原已提现本金不足");
                            String key = "WITHDRAW_RECLASSIFY_" + id;
                            var record = new MerchantSettlementRecord();
                            record.setMerchantId(c.row.getMerchantId());
                            record.setType("WITHDRAW_RECLASSIFY");
                            record.setAmount(BigDecimal.ZERO);
                            record.setBalanceAfter(
                                    accounts.selectByIdForUpdate(c.row.getMerchantId())
                                            .getAvailableBalance());
                            record.setBizType("WITHDRAW");
                            record.setBizId(id);
                            record.setRequestNo(key);
                            record.setRemark("独立核实历史未付款，当前账期重分类原本金");
                            record.setCreateTime(LocalDateTime.now());
                            require(records.insert(record) == 1, "历史调整事实保存失败");
                            // 不经旧 insertRecord 再重复记账；原七池流水存在时显式关联其身份。
                            ledger.record(
                                    c.row.getMerchantId(),
                                    "LEGACY_RECORD:" + key,
                                    "WITHDRAW_RECLASSIFY",
                                    null,
                                    sourceId(c.source.successLedger));
                            withdrawals.adoptProtocol(
                                    c.row,
                                    actor,
                                    "LEGACY_UNPAID",
                                    sourceId(c.source.apply),
                                    sourceId(c.source.success),
                                    sourceId(c.source.successLedger),
                                    true);
                            jdbc.update(
                                    "INSERT INTO merchant_withdraw_payout(withdraw_id,merchant_id,payout_no,status,status_since,create_time,update_time) VALUES(?,?,?,'READY',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))",
                                    id,
                                    c.row.getMerchantId(),
                                    "MWP_" + UUID.randomUUID());
                            withdrawals.captureReminder(id);
                            ledger.annotateWithdrawal(
                                    c.row.getMerchantId(), "LEGACY_RECORD:" + key, id, true);
                            c.protocol = withdrawals.protocol(id);
                            c.r.put("reclassified", true);
                            c.r.put("reclassify_key", key);
                            withdrawals.notify(
                                    c.row,
                                    "HISTORY_RECLASSIFY",
                                    "历史提现未付款已核账",
                                    "原本金已转入本单提现冻结，等待原出款办理或确认未出款后关闭。",
                                    false);
                        }
                        case "restrict-account" -> {
                            require(properties.caseEnabled(), "核账处置入口关闭");
                            accountVersion(c, dto);
                            registry.restrict(c.row.getMerchantId(), actor, dto.getReason(), true);
                            withdrawals.notify(
                                    c.row,
                                    "RECON_RESTRICT:" + (version(c) + 1),
                                    "提现账户保留核查限制",
                                    "账户需独立核查；新增申请及新的开始办理受限，已有真实付款结果继续核实。",
                                    false);
                        }
                    }
                    return finish(c, actor, action, dto, digest, null, null);
                });
    }

    public MerchantWithdrawReviewResult evidence(
            Long actor, Long id, MerchantWithdrawReconciliationDTO dto) {
        return tx.execute(
                t -> {
                    Context c = lock(actor, id);
                    String type = text(dto.getEvidenceType(), 30);
                    require(
                            Set.of("HISTORY", "EXCEPTION_RESOLUTION", "ACCOUNT_RELEASE")
                                    .contains(type),
                            "核账证据类型不合法");
                    String digest = digest(c, actor, "RECON_EVIDENCE", dto, null);
                    var replay = withdrawals.replay(dto.getRequestNo().trim(), digest);
                    if (replay != null) return replay;
                    require(properties.caseEnabled(), "核账证据新建入口关闭");
                    gate(c, dto);
                    expected(c, dto);
                    ensureCase(c, actor);
                    text(dto.getSourceRef(), 200);
                    if (type.equals("HISTORY")) {
                        require(
                                number(c.r, "original_protocol") == 1
                                        && c.r.get("original_status").equals("APPROVED"),
                                "仅历史已通过记录需要外部付款核账");
                        validateHistory(dto);
                    } else {
                        require(
                                Boolean.TRUE.equals(dto.getConfirmedNoUnresolvedPayment()),
                                "必须有依据确认没有未决或相反付款");
                        accountVersion(c, dto);
                        if (type.equals("EXCEPTION_RESOLUTION")) {
                            payoutVersion(c, dto);
                            resolvable(c, dto.getExceptionId());
                        } else
                            require(
                                    one(
                                                    "SELECT merchant_id FROM merchant_withdraw_account_restriction WHERE merchant_id=? AND restricted=true",
                                                    c.row.getMerchantId())
                                            != null,
                                    "账户没有待解除的核查限制");
                    }
                    var key = new GeneratedKeyHolder();
                    jdbc.update(
                            connection -> {
                                var ps =
                                        connection.prepareStatement(
                                                """
                        INSERT INTO merchant_withdraw_reconciliation_evidence(withdraw_id,evidence_type,exception_id,expected_account_version,expected_payout_version,
                          claim,channel_result,channel,payer_account_ref,channel_transaction_no,amount_cents,currency,recipient_digest,paid_time,
                          confirmed_no_unresolved_payment,source_ref,registered_by,create_time) VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,UTC_TIMESTAMP(6))
                        """,
                                                Statement.RETURN_GENERATED_KEYS);
                                Object[] values = {
                                    id,
                                    type,
                                    dto.getExceptionId(),
                                    dto.getExpectedAccountVersion(),
                                    dto.getExpectedPayoutVersion(),
                                    dto.getClaim(),
                                    dto.getChannelResult(),
                                    dto.getChannel(),
                                    dto.getPayerAccountRef(),
                                    transaction(dto.getChannelTransactionNo()),
                                    dto.getAmount() == null ? null : cents(dto.getAmount()),
                                    dto.getCurrency(),
                                    dto.getRecipientDigest(),
                                    paid(dto),
                                    Boolean.TRUE.equals(dto.getConfirmedNoUnresolvedPayment()),
                                    dto.getSourceRef(),
                                    actor
                                };
                                for (int i = 0; i < values.length; i++)
                                    ps.setObject(i + 1, values[i]);
                                return ps;
                            },
                            key);
                    long eid = Objects.requireNonNull(key.getKey()).longValue();
                    if (type.equals("HISTORY"))
                        registry.restrict(c.row.getMerchantId(), actor, "历史外部付款依据待独立核实", false);
                    var result = finish(c, actor, "RECON_EVIDENCE", dto, digest, eid, "PENDING");
                    withdrawals.notify(
                            c.row,
                            "RECON_EVIDENCE:" + eid,
                            "提现核账依据待复核",
                            "核账依据已登记，须另一名管理员复核；没有自动调整资金。",
                            true);
                    return result;
                });
    }

    public MerchantWithdrawReviewResult verify(
            Long actor, Long id, Long evidenceId, MerchantWithdrawReconciliationDTO dto) {
        return tx.execute(
                t -> {
                    Context c = lock(actor, id);
                    var e =
                            one(
                                    "SELECT * FROM merchant_withdraw_reconciliation_evidence WHERE withdraw_id=? AND id=? FOR UPDATE",
                                    id,
                                    evidenceId);
                    require(e != null, "核账证据不存在");
                    String digest = digest(c, actor, "RECON_VERIFY", dto, evidenceId);
                    var replay = withdrawals.replay(dto.getRequestNo().trim(), digest);
                    if (replay != null) return replay;
                    require(c.r != null, "核账单缺失");
                    existingGate(c, dto);
                    expected(c, dto);
                    require(
                            dto.getAccept() != null
                                    && dto.getExpectedEvidenceVersion() != null
                                    && dto.getExpectedEvidenceVersion() == number(e, "row_version")
                                    && e.get("verdict").equals("PENDING"),
                            "证据已复核或版本失效");
                    require(!Objects.equals(actor, number(e, "registered_by")), "核账证据登记人不能复核自己的证据");
                    String verdict = "REJECTED";
                    if (dto.getAccept()) {
                        String type = (String) e.get("evidence_type");
                        if (type.equals("HISTORY")) {
                            String conflict = historyConflict(c, e);
                            String claim = (String) e.get("claim");
                            String prior = (String) c.r.get("conclusion");
                            String conclusion =
                                    claim.equals("SUCCESS")
                                            ? "PAID"
                                            : claim.equals("FAILURE") ? "NOT_PAID" : "UNVERIFIED";
                            String identity =
                                    claim.equals("SUCCESS")
                                            ? withdrawals.hash(
                                                    List.of(
                                                            e.get("channel"),
                                                            e.get("payer_account_ref"),
                                                            e.get("channel_transaction_no")))
                                            : null;
                            if (Set.of("PAID", "NOT_PAID").contains(prior)
                                    && (!prior.equals(conclusion)
                                            || prior.equals("PAID")
                                                    && !Objects.equals(
                                                            c.r.get("accepted_identity"),
                                                            identity)))
                                conflict = "原已核实历史结论不能被相反或另一笔付款覆盖";
                            if (Boolean.TRUE.equals(c.r.get("reclassified")))
                                conflict = "原历史资金已重分类，新依据须核查原调整与出款，不再修改原结论";
                            if (conflict == null
                                    && identity != null
                                    && registry.reserve(identity, id, "HISTORY", evidenceId, actor)
                                            == MerchantWithdrawPaymentRegistry.Reservation.CONFLICT)
                                conflict = "渠道付款流水已被另一提现采信";
                            if (conflict != null) {
                                verdict = "CONFLICT";
                                if (!Set.of("PAID", "NOT_PAID").contains(prior))
                                    c.r.put("conclusion", "DISCREPANCY");
                                registry.restrict(c.row.getMerchantId(), actor, conflict, false);
                                jdbc.update(
                                        "INSERT INTO merchant_withdraw_exception(withdraw_id,evidence_id,evidence_source,actor_id,reason,status,create_time) VALUES(?,?,'HISTORY',?,?,'OPEN',UTC_TIMESTAMP(6))",
                                        id,
                                        evidenceId,
                                        actor,
                                        conflict);
                                withdrawals.notify(
                                        c.row,
                                        "RECON_CONFLICT:" + evidenceId,
                                        "历史提现付款存在差异",
                                        "历史核账依据存在差异，账户保留核查限制；先独立核查原凭证及出款，不能再次付款。",
                                        true);
                            } else {
                                verdict = "ACCEPTED";
                                c.r.put("conclusion", conclusion);
                                if (identity != null) c.r.put("accepted_identity", identity);
                            }
                        } else if (type.equals("EXCEPTION_RESOLUTION")) {
                            require(
                                    number(e, "expected_account_version") == accountVersion(c),
                                    "账户核查版本已变化");
                            require(
                                    number(e, "expected_payout_version") == payoutVersion(c),
                                    "原出款版本已变化");
                            long exceptionId = number(e, "exception_id");
                            resolvable(c, exceptionId);
                            require(
                                    jdbc.update(
                                                    "UPDATE merchant_withdraw_exception SET status='RESOLVED' WHERE id=? AND withdraw_id=? AND status='OPEN'",
                                                    exceptionId,
                                                    id)
                                            == 1,
                                    "异常处置竞争");
                            verdict = "ACCEPTED";
                        } else {
                            require(
                                    number(e, "expected_account_version") == accountVersion(c),
                                    "账户核查版本已变化");
                            require(
                                    unverified(c.row.getMerchantId()) == 0
                                            && jdbc.queryForObject(
                                                            "SELECT COUNT(*) FROM merchant_withdraw_exception x JOIN merchant_withdraw w ON w.id=x.withdraw_id WHERE w.merchant_id=? AND x.status='OPEN'",
                                                            Long.class,
                                                            c.row.getMerchantId())
                                                    == 0,
                                    "还有未核实历史或未解决异常，不能解除账户限制");
                            require(
                                    jdbc.queryForObject(
                                                    "SELECT COUNT(*) FROM merchant_withdraw_payout WHERE merchant_id=? AND status='UNKNOWN'",
                                                    Long.class,
                                                    c.row.getMerchantId())
                                            == 0,
                                    "原出款仍有未知付款，不能解除限制");
                            requireNoPendingPaymentEvidence(c.row.getMerchantId());
                            withdrawals.requireLedger();
                            balanced(c);
                            require(
                                    jdbc.update(
                                                    "UPDATE merchant_withdraw_account_restriction SET restricted=false,manual_hold=false,manual_reason=NULL,actor_id=?,reason=?,row_version=row_version+1,update_time=UTC_TIMESTAMP(6) WHERE merchant_id=? AND row_version=?",
                                                    actor,
                                                    dto.getReason(),
                                                    c.row.getMerchantId(),
                                                    number(e, "expected_account_version"))
                                            == 1,
                                    "账户限制处置竞争");
                            verdict = "ACCEPTED";
                        }
                    }
                    require(
                            jdbc.update(
                                            "UPDATE merchant_withdraw_reconciliation_evidence SET verdict=?,verified_by=?,verdict_reason=?,verified_time=UTC_TIMESTAMP(6),row_version=row_version+1 WHERE id=? AND row_version=? AND verdict='PENDING'",
                                            verdict,
                                            actor,
                                            dto.getReason(),
                                            evidenceId,
                                            e.get("row_version"))
                                    == 1,
                            "核账证据复核竞争");
                    var result = finish(c, actor, "RECON_VERIFY", dto, digest, evidenceId, verdict);
                    String type = (String) e.get("evidence_type");
                    if ("ACCEPTED".equals(verdict))
                        withdrawals.notify(
                                c.row,
                                "RECON_VERIFIED:" + evidenceId,
                                type.equals("ACCOUNT_RELEASE")
                                        ? "提现账户核查限制已解除"
                                        : type.equals("EXCEPTION_RESOLUTION")
                                                ? "原提现异常已独立处置"
                                                : "历史提现付款核账已复核",
                                type.equals("HISTORY")
                                        ? "历史付款核账结论已保存；本次复核没有重复记出款资金。"
                                        : type.equals("EXCEPTION_RESOLUTION")
                                                ? "原异常已处置；资金和出款结局未改写，账户解限另行独立复核。"
                                                : "账户限制已按独立依据复核解除；原付款及资金事实保留。",
                                type.equals("EXCEPTION_RESOLUTION"));
                    return result;
                });
    }

    public MerchantPayoutRecipientVO recipient(
            Long actor, Long id, MerchantWithdrawReconciliationDTO dto) {
        return tx.execute(
                t -> {
                    Context c = lock(actor, id);
                    String digest =
                            digest(c, actor, "RECON_READ_RECIPIENT", dto, dto.getEvidenceId());
                    require(c.r != null, "先形成受控核账单");
                    boolean owner = Objects.equals(actor, number(c.r, "case_owner_id"));
                    var e =
                            dto.getEvidenceId() == null
                                    ? null
                                    : one(
                                            "SELECT registered_by,verdict FROM merchant_withdraw_reconciliation_evidence WHERE id=? AND withdraw_id=?",
                                            dto.getEvidenceId(),
                                            id);
                    require(
                            owner
                                    || e != null
                                            && e.get("verdict").equals("PENDING")
                                            && !Objects.equals(actor, number(e, "registered_by")),
                            "仅本单核账经办人或待复核依据的独立核查人可查看");
                    var replay = withdrawals.replay(dto.getRequestNo().trim(), digest);
                    if (replay == null) {
                        expected(c, dto);
                        withdrawals.action(
                                id,
                                dto.getRequestNo().trim(),
                                digest,
                                actor,
                                "RECON_READ_RECIPIENT",
                                version(c),
                                version(c),
                                dto.getReason(),
                                result(c, version(c), dto.getEvidenceId(), null));
                    }
                    return new MerchantPayoutRecipientVO(
                            null,
                            c.row.getAmount(),
                            "CNY",
                            c.row.getAccountName(),
                            c.row.getAccountNo(),
                            c.row.getBankName(),
                            recipientDigest(c.row));
                });
    }

    public MerchantWithdrawReconciliationVO detail(Long actor, Long id) {
        ready(actor);
        return reads.execute(
                t -> {
                    var row = plainWithdraw(id);
                    var r =
                            one(
                                    "SELECT * FROM merchant_withdraw_reconciliation WHERE withdraw_id=?",
                                    id);
                    var source = source(row);
                    var v = new MerchantWithdrawVO();
                    v.setId(id);
                    v.setMerchantId(row.getMerchantId());
                    v.setAmount(row.getAmount());
                    v.setStatus(row.getStatus());
                    v.setAccountName(row.getAccountName());
                    v.setAccountNo(row.getAccountNo());
                    v.setBankName(row.getBankName());
                    v.setCreateTime(row.getCreateTime());
                    withdrawals.enrich(v);
                    if (v.getVersion() == null) v.setVersion(0L);
                    var restriction =
                            one(
                                    "SELECT * FROM merchant_withdraw_account_restriction WHERE merchant_id=?",
                                    row.getMerchantId());
                    var amounts = amounts(row.getMerchantId());
                    require(amounts != null, "原商家账户缺失，须先核查恢复");
                    List<String> allowed = new ArrayList<>();
                    boolean scoped = properties.merchantIds().contains(row.getMerchantId());
                    if (scoped && properties.caseEnabled())
                        allowed.addAll(List.of("evidence", "restrict-account"));
                    if (scoped
                            && properties.adoptPendingEnabled()
                            && v.getProtocolVersion() == 1
                            && row.getStatus().equals("PENDING")) allowed.add("adopt-pending");
                    if (scoped
                            && properties.reclassifyEnabled()
                            && v.getProtocolVersion() == 1
                            && row.getStatus().equals("APPROVED")
                            && r != null
                            && r.get("conclusion").equals("NOT_PAID")
                            && !hasPendingHistoricalEvidence(id)) allowed.add("reclassify-unpaid");
                    if (r != null) allowed.add("recipient");
                    var facts =
                            jdbc.queryForList(
                                    "SELECT * FROM merchant_withdraw_reconciliation_evidence WHERE withdraw_id=? ORDER BY id DESC LIMIT 101",
                                    id);
                    var evidence =
                            facts.stream()
                                    .limit(100)
                                    .map(
                                            e -> {
                                                var item = safeTimes(e);
                                                item.put(
                                                        "canVerify",
                                                        e.get("verdict").equals("PENDING")
                                                                && !Objects.equals(
                                                                        actor,
                                                                        number(
                                                                                e,
                                                                                "registered_by")));
                                                return item;
                                            })
                                    .toList();
                    var exceptions =
                            jdbc
                                    .queryForList(
                                            "SELECT * FROM merchant_withdraw_exception WHERE withdraw_id=? ORDER BY id DESC LIMIT 100",
                                            id)
                                    .stream()
                                    .map(this::safeTimes)
                                    .toList();
                    return new MerchantWithdrawReconciliationVO(
                            v,
                            r == null ? 0 : number(r, "row_version"),
                            r == null ? "UNVERIFIED" : (String) r.get("conclusion"),
                            r != null && Boolean.TRUE.equals(r.get("reclassified")),
                            r == null ? null : number(r, "case_owner_id"),
                            source.apply,
                            source.success,
                            source.successLedger,
                            BigDecimal.valueOf(amounts[0], 2),
                            BigDecimal.valueOf(amounts[1], 2),
                            BigDecimal.valueOf(amounts[2], 2),
                            BigDecimal.valueOf(amounts[3], 2),
                            isBalanced(row.getMerchantId(), amounts),
                            restriction != null
                                    && Boolean.TRUE.equals(restriction.get("restricted")),
                            restriction != null
                                    && Boolean.TRUE.equals(restriction.get("manual_hold")),
                            restriction == null ? 0 : number(restriction, "row_version"),
                            unverified(row.getMerchantId()),
                            r == null ? properties.batchRef() : (String) r.get("batch_ref"),
                            r == null
                                    ? properties.backupRestoreRef()
                                    : (String) r.get("backup_restore_ref"),
                            capabilities.serverUuid(),
                            allowed,
                            evidence,
                            exceptions,
                            facts.size() > 100,
                            now().atOffset(ZoneOffset.UTC));
                });
    }

    private static class Context {
        final MerchantWithdraw row;
        final Source source;
        Map<String, Object> r, protocol;

        Context(
                MerchantWithdraw row,
                Source source,
                Map<String, Object> r,
                Map<String, Object> protocol) {
            this.row = row;
            this.source = source;
            this.r = r;
            this.protocol = protocol;
        }
    }

    private record Source(
            Map<String, Object> apply,
            Map<String, Object> success,
            Map<String, Object> successLedger,
            MerchantFundLedgerService.Balances accountBaseline,
            Map<String, Set<String>> payerAccounts) {}

    private Context lock(Long actor, Long id) {
        ready(actor);
        var located = plainWithdraw(id);
        withdrawals.lockAccountForReconciliation(located.getMerchantId());
        var row = withdrawals.lockedWithdraw(id);
        require(row.getMerchantId().equals(located.getMerchantId()), "提现门店身份已变化");
        var r =
                one(
                        "SELECT * FROM merchant_withdraw_reconciliation WHERE withdraw_id=? FOR UPDATE",
                        id);
        var protocol = withdrawals.protocol(id);
        var c = new Context(row, source(row), r, protocol);
        if (r != null)
            require(
                    r.get("original_digest")
                            .equals(originalDigest(row, (String) r.get("original_status"))),
                    "原提现本金或收款快照已变化");
        return c;
    }

    private void ready(Long actor) {
        require(capabilities.ready() && registry.ready(), "历史核账 V25 迁移未完成");
        require(actor != null && actor > 0, "缺少认证管理员");
    }

    private void gate(Context c, MerchantWithdrawReconciliationDTO dto) {
        require(properties.merchantIds().contains(c.row.getMerchantId()), "该门店不在已审核核账范围内");
        if (c.r != null) {
            existingGate(c, dto);
            return;
        }
        require(
                Objects.equals(properties.batchRef(), dto.getBatchRef())
                        && Objects.equals(properties.backupRestoreRef(), dto.getBackupRestoreRef())
                        && Objects.equals(properties.targetServerUuid(), capabilities.serverUuid()),
                "核账批次、恢复依据或目标身份不匹配");
    }

    private void existingGate(Context c, MerchantWithdrawReconciliationDTO dto) {
        require(
                Objects.equals(c.r.get("batch_ref"), dto.getBatchRef())
                        && Objects.equals(c.r.get("backup_restore_ref"), dto.getBackupRestoreRef())
                        && capabilities.acceptsOriginalServer(
                                (String) c.r.get("target_server_uuid")),
                "原核账单的批次、恢复依据或目标身份不匹配");
    }

    private void expected(Context c, MerchantWithdrawReconciliationDTO d) {
        require(
                d.getExpectedVersion() != null && d.getExpectedVersion() == version(c),
                "核账版本已变化，请刷新");
    }

    private long version(Context c) {
        return c.r == null ? 0 : number(c.r, "row_version");
    }

    private void ensureCase(Context c, Long actor) {
        if (c.r != null) return;
        try {
            jdbc.update(
                    """
                    INSERT INTO merchant_withdraw_reconciliation(withdraw_id,merchant_id,original_status,original_protocol,case_owner_id,original_digest,source_snapshot,
                      batch_ref,backup_restore_ref,target_server_uuid,create_time,update_time) VALUES(?,?,?,?,?,?,?,?,?,?,UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))
                    """,
                    c.row.getId(),
                    c.row.getMerchantId(),
                    c.row.getStatus(),
                    c.protocol == null ? 1 : 2,
                    actor,
                    originalDigest(c.row, c.row.getStatus()),
                    json.writeValueAsString(c.source),
                    properties.batchRef(),
                    properties.backupRestoreRef(),
                    capabilities.serverUuid());
        } catch (Exception ex) {
            if (ex instanceof RuntimeException runtime) throw runtime;
            throw new IllegalStateException(ex);
        }
        c.r =
                one(
                        "SELECT * FROM merchant_withdraw_reconciliation WHERE withdraw_id=? FOR UPDATE",
                        c.row.getId());
    }

    private void sources(Context c, MerchantWithdrawReconciliationDTO d, boolean success) {
        require(
                c.source.apply != null
                        && Objects.equals(sourceId(c.source.apply), d.getOriginalApplyRecordId())
                        && number(c.source.apply, "amount_cents") == -cents(c.row.getAmount()),
                "原申请资金流水不匹配或缺失");
        if (success) {
            require(
                    c.source.success != null
                            && Objects.equals(
                                    sourceId(c.source.success), d.getOriginalSuccessRecordId())
                            && number(c.source.success, "amount_cents")
                                    == -cents(c.row.getAmount()),
                    "原已提现资金流水不匹配或缺失");
            require(
                    Objects.equals(
                            sourceId(c.source.successLedger), d.getOriginalSuccessLedgerId()),
                    "原七池流水身份不匹配");
            if (c.source.successLedger != null)
                require(
                        number(c.source.successLedger, "withdrawn_delta")
                                        == cents(c.row.getAmount())
                                && number(c.source.successLedger, "withdraw_hold_delta")
                                        == -cents(c.row.getAmount()),
                        "原成功七池流水变化不匹配");
        }
        Source original = readSource((String) c.r.get("source_snapshot"));
        require(
                sameSource(original.apply, c.source.apply)
                        && (!success
                                || sameSource(original.success, c.source.success)
                                        && sameSource(
                                                original.successLedger, c.source.successLedger)),
                "原账本来源已变化，须重新核查");
    }

    private Source source(MerchantWithdraw row) {
        var apply = record(row, "WITHDRAW_APPLY", "WITHDRAW_APPLY_" + row.getId());
        var success = record(row, "WITHDRAW_SUCCESS", "WITHDRAW_SUCCESS_" + row.getId());
        Map<String, Object> originalLedger = null;
        if (ledger.ready() && success != null)
            originalLedger =
                    one(
                            "SELECT id,event_type,event_key,origin_ledger_id,withdrawn_delta,withdraw_hold_delta,before_json,after_json,DATE_FORMAT(create_time,'%Y-%m-%dT%H:%i:%s.%f') AS original_created_at FROM merchant_fund_ledger WHERE merchant_id=? AND event_key=? AND event_type='WITHDRAW_SUCCESS'",
                            row.getMerchantId(),
                            MerchantFundLedgerService.key(
                                    "LEGACY_RECORD:" + success.get("request_no")));
        return new Source(
                apply,
                success,
                originalLedger,
                ledger.ready() ? ledger.snapshot(row.getMerchantId()) : null,
                payoutProperties.payerAccounts());
    }

    private Map<String, Object> record(MerchantWithdraw row, String type, String key) {
        return one(
                "SELECT id,type,request_no,biz_id,CAST(amount*100 AS SIGNED) AS amount_cents,CAST(balance_after*100 AS SIGNED) AS balance_after_cents,SHA2(COALESCE(remark,''),256) AS remark_digest,DATE_FORMAT(create_time,'%Y-%m-%dT%H:%i:%s.%f') AS original_created_at FROM merchant_settlement_record WHERE merchant_id=? AND biz_type='WITHDRAW' AND biz_id=? AND type=? AND request_no=?",
                row.getMerchantId(), row.getId(), type, key);
    }

    private long[] amounts(Long merchant) {
        return jdbc.queryForObject(
                """
                SELECT (SELECT COALESCE(SUM(CASE WHEN s.withdraw_id IS NOT NULL THEN s.hold_cents WHEN w.status='PENDING' THEN w.amount*100 ELSE 0 END),0)
                        FROM merchant_withdraw w LEFT JOIN merchant_withdraw_protocol s ON s.withdraw_id=w.id WHERE w.merchant_id=a.merchant_id),
                      a.pending_balance*100,
                      (SELECT COALESCE(SUM(CASE WHEN s.withdraw_id IS NULL AND w.status='APPROVED' THEN w.amount*100 WHEN p.hold_outcome='CONSUMED' THEN s.original_cents ELSE 0 END),0)
                       FROM merchant_withdraw w LEFT JOIN merchant_withdraw_protocol s ON s.withdraw_id=w.id LEFT JOIN merchant_withdraw_payout p ON p.withdraw_id=w.id WHERE w.merchant_id=a.merchant_id),
                      a.withdrawn_amount*100 FROM merchant_account a WHERE a.merchant_id=?
                """,
                (rs, n) -> new long[] {rs.getLong(1), rs.getLong(2), rs.getLong(3), rs.getLong(4)},
                merchant);
    }

    private boolean isBalanced(Long merchant, long[] values) {
        if (values == null || values[0] != values[1] || values[2] != values[3] || !ledger.ready())
            return false;
        var p = ledger.snapshot(merchant);
        if (p.earned()
                != p.pending()
                        + p.available()
                        + p.afterSale()
                        + p.withdrawHold()
                        + p.withdrawn()
                        - p.debt()) return false;
        var checkpoint =
                one(
                        "SELECT balances_json FROM merchant_fund_checkpoint WHERE merchant_id=?",
                        merchant);
        if (checkpoint == null)
            return jdbc.queryForObject(
                            "SELECT COUNT(*) FROM merchant_fund_ledger WHERE merchant_id=?",
                            Long.class,
                            merchant)
                    == 0;
        try {
            return p.equals(
                    json.readValue(
                            (String) checkpoint.get("balances_json"),
                            MerchantFundLedgerService.Balances.class));
        } catch (Exception ex) {
            throw new IllegalStateException("Invalid fund checkpoint", ex);
        }
    }

    private void balanced(Context c) {
        require(
                isBalanced(c.row.getMerchantId(), amounts(c.row.getMerchantId())),
                "逐单冻结、已提现来源或七池余额不一致，不能自动更正");
    }

    private boolean hasPendingHistoricalEvidence(Long id) {
        // 旧 NOT_PAID 结论不能替新登记的依据作结论，先独立核清再改变原本金分类。
        return jdbc.queryForObject(
                """
                SELECT EXISTS(SELECT 1 FROM merchant_withdraw_reconciliation_evidence
                  WHERE withdraw_id=? AND evidence_type='HISTORY' AND verdict='PENDING')
                """,
                Boolean.class,
                id);
    }

    private void requireNoPendingPaymentEvidence(Long merchantId) {
        // 重分类后的单据不再属于旧单统计，但原证据仍可能未决；解限须在账户锁内检查全账户。
        require(
                Boolean.FALSE.equals(
                        jdbc.queryForObject(
                                """
                SELECT EXISTS(SELECT 1 FROM merchant_withdraw w WHERE w.merchant_id=? AND
                  (EXISTS(SELECT 1 FROM merchant_withdraw_evidence e
                    WHERE e.withdraw_id=w.id AND e.verdict='PENDING')
                   OR EXISTS(SELECT 1 FROM merchant_withdraw_reconciliation_evidence e
                    WHERE e.withdraw_id=w.id AND e.evidence_type='HISTORY' AND e.verdict='PENDING')))
                """,
                                Boolean.class,
                                merchantId)),
                "账户仍有待复核付款依据，不能解除账户限制");
    }

    private long unverified(Long merchant) {
        return jdbc.queryForObject(
                "SELECT COUNT(*) FROM merchant_withdraw w LEFT JOIN merchant_withdraw_protocol p ON p.withdraw_id=w.id LEFT JOIN merchant_withdraw_reconciliation r ON r.withdraw_id=w.id WHERE w.merchant_id=? AND w.status='APPROVED' AND p.withdraw_id IS NULL AND (r.withdraw_id IS NULL OR r.conclusion<>'PAID')",
                Long.class,
                merchant);
    }

    private long accountVersion(Context c) {
        var r =
                one(
                        "SELECT row_version FROM merchant_withdraw_account_restriction WHERE merchant_id=? FOR UPDATE",
                        c.row.getMerchantId());
        return r == null ? 0 : number(r, "row_version");
    }

    private void accountVersion(Context c, MerchantWithdrawReconciliationDTO d) {
        require(
                d.getExpectedAccountVersion() != null
                        && d.getExpectedAccountVersion() == accountVersion(c),
                "账户核查版本已变化");
    }

    private long payoutVersion(Context c) {
        return c.protocol == null ? 0 : number(c.protocol, "row_version");
    }

    private void payoutVersion(Context c, MerchantWithdrawReconciliationDTO d) {
        require(
                d.getExpectedPayoutVersion() != null
                        && d.getExpectedPayoutVersion() == payoutVersion(c),
                "原出款版本已变化");
    }

    private long openExceptions(Long id) {
        return jdbc.queryForObject(
                "SELECT COUNT(*) FROM merchant_withdraw_exception WHERE withdraw_id=? AND status='OPEN'",
                Long.class,
                id);
    }

    private void resolvable(Context c, Long exceptionId) {
        require(exceptionId != null, "异常身份不能为空");
        var x =
                one(
                        "SELECT * FROM merchant_withdraw_exception WHERE id=? AND withdraw_id=? AND status='OPEN' FOR UPDATE",
                        exceptionId,
                        c.row.getId());
        require(x != null, "原异常不存在或已处置");
        require(x.get("evidence_id") != null, "缺少可追溯原证据，不能普通解除");
        String sourceTable =
                "HISTORY".equals(x.get("evidence_source"))
                        ? "merchant_withdraw_reconciliation_evidence"
                        : "merchant_withdraw_evidence";
        var e =
                one(
                        "SELECT verdict,channel_result FROM "
                                + sourceTable
                                + " WHERE id=? AND withdraw_id=?",
                        x.get("evidence_id"),
                        c.row.getId());
        require(
                e != null && Set.of("REJECTED", "CONFLICT").contains(e.get("verdict")),
                "先独立驳回或核实原无效证据");
        require(
                !Set.of("PARTIAL_PAYMENT", "RETURNED").contains(e.get("channel_result")),
                "部分付款或退汇须独立资金核账方案，不能通过无效证据接口解除");
    }

    private void validateHistory(MerchantWithdrawReconciliationDTO d) {
        require(
                Set.of("SUCCESS", "FAILURE", "UNKNOWN").contains(Objects.toString(d.getClaim(), ""))
                        && Set.of(
                                        "PAID",
                                        "NOT_PAID",
                                        "UNKNOWN",
                                        "ACCEPTED",
                                        "PARTIAL_PAYMENT",
                                        "RETURNED")
                                .contains(Objects.toString(d.getChannelResult(), "")),
                "历史付款主张不合法");
        text(d.getChannel(), 80);
        text(d.getPayerAccountRef(), 100);
        cents(d.getAmount());
        require(
                d.getCurrency() != null
                        && d.getCurrency().matches("[A-Z]{3}")
                        && d.getRecipientDigest() != null
                        && d.getRecipientDigest().matches("[a-f0-9]{64}"),
                "历史币种或收款摘要不合法");
    }

    private String historyConflict(Context c, Map<String, Object> e) {
        var approvedAccounts = readSource((String) c.r.get("source_snapshot")).payerAccounts;
        if (approvedAccounts == null
                || !approvedAccounts
                        .getOrDefault((String) e.get("channel"), Set.of())
                        .contains(e.get("payer_account_ref"))) return "历史付款命名空间未在原核账批次已审核渠道及账户引用中";
        if (number(e, "amount_cents") != cents(c.row.getAmount())
                || !"CNY".equals(e.get("currency"))
                || !recipientDigest(c.row).equals(e.get("recipient_digest")))
            return "历史本金、币种或收款信息不匹配";
        String claim = (String) e.get("claim"), result = (String) e.get("channel_result");
        if (claim.equals("SUCCESS")
                && (!result.equals("PAID")
                        || Objects.toString(e.get("channel_transaction_no"), "").isBlank()
                        || e.get("paid_time") == null
                        || local(e.get("paid_time")).isAfter(now()))) return "历史成功必须有可核实全额付款事实";
        if (claim.equals("FAILURE") && (!result.equals("NOT_PAID") || e.get("paid_time") != null))
            return "历史未付款必须是确定没有付款，不能猜测";
        if (claim.equals("UNKNOWN") && !Set.of("UNKNOWN", "ACCEPTED").contains(result))
            return "历史未核实主张与渠道事实冲突";
        return null;
    }

    private String digest(
            Context c,
            Long actor,
            String action,
            MerchantWithdrawReconciliationDTO d,
            Object extra) {
        MerchantWithdrawalCoordinator.requestNo(d.getRequestNo());
        text(d.getReason(), 200);
        require(d.getExpectedVersion() != null && d.getExpectedVersion() >= 0, "核账预期版本不能为空");
        return withdrawals.hash(
                Arrays.asList(
                        action,
                        actor,
                        c.row.getId(),
                        withdrawals.applicationIdentity(c.row),
                        d.getExpectedVersion(),
                        d.getReason(),
                        d.getBatchRef(),
                        d.getBackupRestoreRef(),
                        d.getOriginalApplyRecordId(),
                        d.getOriginalSuccessRecordId(),
                        d.getOriginalSuccessLedgerId(),
                        d.getAllowPreJournalSource(),
                        d.getExpectedAccountVersion(),
                        d.getExpectedPayoutVersion(),
                        d.getExpectedEvidenceVersion(),
                        d.getAccept(),
                        d.getExceptionId(),
                        d.getEvidenceId(),
                        d.getEvidenceType(),
                        d.getClaim(),
                        d.getChannelResult(),
                        d.getChannel(),
                        d.getPayerAccountRef(),
                        transaction(d.getChannelTransactionNo()),
                        d.getAmount() == null ? null : cents(d.getAmount()),
                        d.getCurrency(),
                        d.getRecipientDigest(),
                        Objects.toString(paid(d), ""),
                        d.getSourceRef(),
                        d.getConfirmedNoUnresolvedPayment(),
                        extra));
    }

    private MerchantWithdrawReviewResult finish(
            Context c,
            Long actor,
            String action,
            MerchantWithdrawReconciliationDTO d,
            String digest,
            Long eid,
            String verdict) {
        long before = version(c);
        require(
                jdbc.update(
                                "UPDATE merchant_withdraw_reconciliation SET row_version=row_version+1,conclusion=?,accepted_identity=?,reclassified=?,reclassify_key=?,update_time=UTC_TIMESTAMP(6) WHERE withdraw_id=? AND row_version=?",
                                c.r.get("conclusion"),
                                c.r.get("accepted_identity"),
                                c.r.get("reclassified"),
                                c.r.get("reclassify_key"),
                                c.row.getId(),
                                before)
                        == 1,
                "核账并发竞争");
        var result = result(c, before + 1, eid, verdict);
        withdrawals.action(
                c.row.getId(),
                d.getRequestNo().trim(),
                digest,
                actor,
                action,
                before,
                before + 1,
                d.getReason(),
                result,
                eid);
        return result;
    }

    private MerchantWithdrawReviewResult result(
            Context c, long rversion, Long eid, String verdict) {
        var p = one("SELECT * FROM merchant_withdraw_payout WHERE withdraw_id=?", c.row.getId());
        return new MerchantWithdrawReviewResult(
                c.row.getId(),
                c.protocol == null ? 1 : 2,
                c.protocol == null ? 0 : number(c.protocol, "row_version"),
                c.row.getStatus(),
                p == null ? null : (String) p.get("payout_no"),
                p == null ? null : (String) p.get("status"),
                p == null ? null : nullableNumber(p.get("handler_id")),
                eid,
                verdict,
                p == null ? null : (String) p.get("hold_outcome"),
                p == null ? null : number(p, "offset_cents"),
                p == null ? null : number(p, "reserved_cents"),
                rversion,
                c.r == null ? null : (String) c.r.get("conclusion"),
                accountVersion(c));
    }

    private String originalDigest(MerchantWithdraw row, String status) {
        return withdrawals.hash(
                Arrays.asList(row.getId(), withdrawals.applicationIdentity(row), status));
    }

    private String recipientDigest(MerchantWithdraw row) {
        return withdrawals.hash(
                List.of(row.getAccountName(), row.getAccountNo(), row.getBankName()));
    }

    private Source readSource(String raw) {
        try {
            return json.readValue(raw, Source.class);
        } catch (Exception ex) {
            throw new IllegalStateException("Invalid original accounting source", ex);
        }
    }

    private boolean sameSource(Object first, Object second) {
        try {
            return json.writeValueAsString(first).equals(json.writeValueAsString(second));
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    private MerchantWithdraw plainWithdraw(Long id) {
        var rows =
                jdbc.query(
                        "SELECT * FROM merchant_withdraw WHERE id=?",
                        new BeanPropertyRowMapper<>(MerchantWithdraw.class),
                        id);
        require(!rows.isEmpty(), "提现申请不存在");
        return rows.getFirst();
    }

    private Map<String, Object> one(String sql, Object... values) {
        var rows = jdbc.queryForList(sql, values);
        return rows.isEmpty() ? null : rows.getFirst();
    }

    private Map<String, Object> safeTimes(Map<String, Object> source) {
        var copy = new LinkedHashMap<>(source);
        copy.replaceAll(
                (k, v) ->
                        v instanceof LocalDateTime || v instanceof java.sql.Timestamp
                                ? local(v).atOffset(ZoneOffset.UTC)
                                : v);
        return copy;
    }

    private LocalDateTime now() {
        return jdbc.queryForObject("SELECT UTC_TIMESTAMP(6)", LocalDateTime.class);
    }

    private static LocalDateTime paid(MerchantWithdrawReconciliationDTO d) {
        return d.getPaidTime() == null
                ? null
                : d.getPaidTime()
                        .withOffsetSameInstant(ZoneOffset.UTC)
                        .toLocalDateTime()
                        .withNano(d.getPaidTime().getNano() / 1000 * 1000);
    }

    private static LocalDateTime local(Object v) {
        return v instanceof LocalDateTime t ? t : ((java.sql.Timestamp) v).toLocalDateTime();
    }

    private static Long nullableNumber(Object value) {
        return value == null ? null : ((Number) value).longValue();
    }

    private static long number(Map<String, Object> value, String key) {
        return ((Number) value.get(key)).longValue();
    }

    private static Long sourceId(Map<String, Object> value) {
        return value == null ? null : number(value, "id");
    }

    private static long cents(BigDecimal value) {
        require(
                value != null
                        && value.signum() >= 0
                        && value.compareTo(new BigDecimal("99999999.99")) <= 0,
                "核账金额不合法");
        try {
            return value.setScale(2, RoundingMode.UNNECESSARY).movePointRight(2).longValueExact();
        } catch (ArithmeticException ex) {
            throw new BusinessException(409, "金额须精确到分");
        }
    }

    private static String transaction(String value) {
        if (value == null) return "";
        require(value.trim().length() <= 150, "流水引用超长");
        return value.trim();
    }

    private static String text(String value, int length) {
        require(value != null && !value.isBlank() && value.length() <= length, "核账必填信息缺失或超长");
        return value;
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new BusinessException(409, message);
    }
}
