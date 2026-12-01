package com.foodorder.merchant.service.impl;

import com.foodorder.common.exception.BusinessException;
import com.foodorder.merchant.config.MerchantPayoutCapabilities;
import com.foodorder.merchant.config.MerchantPayoutProperties;
import com.foodorder.merchant.dto.MerchantPayoutActionDTO;
import com.foodorder.merchant.dto.MerchantPayoutEvidenceDTO;
import com.foodorder.merchant.dto.MerchantPayoutVerifyDTO;
import com.foodorder.merchant.entity.MerchantWithdraw;
import com.foodorder.merchant.mapper.MerchantAccountMapper;
import com.foodorder.merchant.vo.MerchantPayoutDetailVO;
import com.foodorder.merchant.vo.MerchantPayoutRecipientVO;
import com.foodorder.merchant.vo.MerchantWithdrawReviewResult;
import com.foodorder.merchant.vo.MerchantWithdrawVO;
import org.springframework.beans.factory.annotation.Autowired;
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
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** 人工出款登记与复核；不调用银行、不重建出款身份、不以超时释放资金。 */
@Service
public class MerchantPayoutCoordinator {
    private static final Set<String> TERMINAL = Set.of("SUCCEEDED", "FAILED", "CANCELLED");
    private final JdbcTemplate jdbc;
    private final MerchantWithdrawalCoordinator withdrawals;
    private final MerchantAccountMapper accounts;
    private final MerchantPayoutProperties properties;
    private final boolean ready;
    private final TransactionTemplate tx;
    private final TransactionTemplate reads;
    private final MerchantWithdrawPaymentRegistry paymentRegistry;

    /** 保留原构造器给既有测试和直接调用方：不登记付款身份。 */
    public MerchantPayoutCoordinator(
            JdbcTemplate jdbc,
            MerchantWithdrawalCoordinator withdrawals,
            MerchantAccountMapper accounts,
            MerchantPayoutProperties properties,
            MerchantPayoutCapabilities capabilities,
            PlatformTransactionManager manager) {
        this(jdbc, withdrawals, accounts, properties, capabilities, manager, null);
    }

    @Autowired
    public MerchantPayoutCoordinator(
            JdbcTemplate jdbc,
            MerchantWithdrawalCoordinator withdrawals,
            MerchantAccountMapper accounts,
            MerchantPayoutProperties properties,
            MerchantPayoutCapabilities capabilities,
            PlatformTransactionManager manager,
            MerchantWithdrawPaymentRegistry paymentRegistry) {
        this.jdbc = jdbc;
        this.withdrawals = withdrawals;
        this.accounts = accounts;
        this.properties = properties;
        ready = capabilities.ready();
        tx = new TransactionTemplate(manager);
        tx.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        reads = new TransactionTemplate(manager);
        reads.setReadOnly(true);
        reads.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
        this.paymentRegistry = paymentRegistry;
    }

    public MerchantWithdrawReviewResult act(
            Long actor, Long id, String action, MerchantPayoutActionDTO dto) {
        require(
                Set.of(
                                "claim",
                                "release",
                                "start",
                                "takeover",
                                "cancel-before-start",
                                "mark-unknown")
                        .contains(action),
                "不支持的出款动作");
        return tx.execute(
                t -> {
                    Context c = lock(actor, id);
                    String digest = digest(c, actor, action, dto, null);
                    var replay = withdrawals.replay(dto.getRequestNo().trim(), digest);
                    if (replay != null) return replay;
                    expected(c, dto);
                    require("HELD".equals(c.p.get("hold_outcome")), "原出款已关闭");
                    String state = state(c);
                    boolean wasUnknown = state.equals("UNKNOWN");
                    switch (action) {
                        case "claim" -> {
                            require(
                                    state.equals("READY") && c.p.get("handler_id") == null,
                                    "出款已被认领或不在待办理状态");
                            c.p.put("handler_id", actor);
                        }
                        case "release" -> {
                            require(state.equals("READY"), "已开始办理不能释放经办责任");
                            handler(c, actor);
                            c.p.put("handler_id", null);
                        }
                        case "start" -> {
                            require(
                                    state.equals("READY") && c.p.get("started_time") == null,
                                    "已开始办理，不得重复转账");
                            handler(c, actor);
                            withdrawals.requireUnrestricted(c.row.getMerchantId());
                            requireNoException(c);
                            withdrawals.requireLedger();
                            String channel = text(dto.getChannel(), 80),
                                    payer = text(dto.getPayerAccountRef(), 100);
                            require(properties.permits(channel, payer), "开始办理入口关闭或付款账户未获配置许可");
                            c.p.put("channel", channel);
                            c.p.put("payer_account_ref", payer);
                            c.p.put("started_time", now());
                            transition(c, "PROCESSING");
                        }
                        case "takeover" -> {
                            require(
                                    Set.of("PROCESSING", "UNKNOWN").contains(state),
                                    "仅处理中或结果未知的原出款可核查接管");
                            require(
                                    !Objects.equals(longOrNull(c.p.get("handler_id")), actor),
                                    "已经是当前经办人");
                            require(
                                    Boolean.TRUE.equals(dto.getCheckedOriginalPayout()),
                                    "接管前必须核查原出款记录，不能再次付款");
                            c.p.put("handler_id", actor); // 保留原状态、开始时间、渠道、出款号及未知起点。
                        }
                        case "mark-unknown" -> {
                            require(
                                    Set.of("PROCESSING", "UNKNOWN").contains(state),
                                    "尚未开始或已关闭的出款不能改为未知");
                            handler(c, actor);
                            unknown(c, dto.getReason());
                        }
                        case "cancel-before-start" -> {
                            require(
                                    state.equals("READY") && c.p.get("started_time") == null,
                                    "已开始办理不能直接终止或释放");
                            require(
                                    Boolean.TRUE.equals(dto.getConfirmedNoExternalPayment()),
                                    "必须确认没有任何外部付款");
                            requireNoException(c);
                            release(c, "CANCELLED");
                        }
                        default -> throw new IllegalStateException(action);
                    }
                    var result = finish(c, actor, action, dto, digest, null, null);
                    if (action.equals("cancel-before-start")) notifyTerminal(c, "CANCELLED");
                    else if (action.equals("mark-unknown") && !wasUnknown) notifyUnknown(c);
                    return result;
                });
    }

    public MerchantPayoutRecipientVO recipient(Long actor, Long id, MerchantPayoutActionDTO dto) {
        return tx.execute(
                t -> {
                    Context c = lock(actor, id);
                    String digest = digest(c, actor, "READ_RECIPIENT", dto, null);
                    handler(c, actor);
                    require(!TERMINAL.contains(state(c)), "已关闭出款不再开放完整收款信息");
                    var replay = withdrawals.replay(dto.getRequestNo().trim(), digest);
                    if (replay == null) {
                        expected(c, dto);
                        withdrawals.action(
                                id,
                                dto.getRequestNo().trim(),
                                digest,
                                actor,
                                "READ_RECIPIENT",
                                version(c),
                                version(c),
                                dto.getReason(),
                                result(c, version(c), null, null));
                    }
                    return new MerchantPayoutRecipientVO(
                            (String) c.p.get("payout_no"),
                            c.row.getAmount(),
                            "CNY",
                            c.row.getAccountName(),
                            c.row.getAccountNo(),
                            c.row.getBankName(),
                            recipientDigest(c.row));
                });
    }

    public MerchantWithdrawReviewResult evidence(
            Long actor, Long id, MerchantPayoutEvidenceDTO dto) {
        return tx.execute(
                t -> {
                    Context c = lock(actor, id);
                    var values = evidenceValues(dto);
                    String digest = digest(c, actor, "REGISTER_EVIDENCE", dto, values);
                    var replay = withdrawals.replay(dto.getRequestNo().trim(), digest);
                    if (replay != null) return replay;
                    expected(c, dto);
                    if (!TERMINAL.contains(state(c))) {
                        require(
                                Set.of("PROCESSING", "UNKNOWN").contains(state(c)),
                                "开始办理后才可登记结果依据");
                        handler(c, actor);
                    }
                    var key = new GeneratedKeyHolder();
                    jdbc.update(
                            connection -> {
                                var ps =
                                        connection.prepareStatement(
                                                """
                        INSERT INTO merchant_withdraw_evidence(withdraw_id,payout_no,claim,channel,payer_account_ref,
                          channel_transaction_no,amount_cents,currency,recipient_digest,paid_time,source_ref,registered_by,
                          channel_result,create_time) VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,UTC_TIMESTAMP(6))
                        """,
                                                Statement.RETURN_GENERATED_KEYS);
                                Object[] args = {
                                    id,
                                    c.p.get("payout_no"),
                                    dto.getClaim(),
                                    dto.getChannel(),
                                    dto.getPayerAccountRef(),
                                    normalizedTransaction(dto.getChannelTransactionNo()),
                                    cents(dto.getAmount()),
                                    dto.getCurrency(),
                                    dto.getRecipientDigest(),
                                    paidTime(dto),
                                    dto.getSourceRef(),
                                    actor,
                                    dto.getChannelResult()
                                };
                                for (int i = 0; i < args.length; i++) ps.setObject(i + 1, args[i]);
                                return ps;
                            },
                            key);
                    Long evidenceId = Objects.requireNonNull(key.getKey()).longValue();
                    var e = lockedEvidence(id, evidenceId);
                    String mismatch = mismatch(c, e);
                    if (TERMINAL.contains(state(c)))
                        exception(c, evidenceId, actor, "关闭后出现新付款依据，须核查原出款");
                    else if (mismatch != null) exception(c, evidenceId, actor, mismatch);
                    var result =
                            finish(
                                    c,
                                    actor,
                                    "REGISTER_EVIDENCE",
                                    dto,
                                    digest,
                                    evidenceId,
                                    "PENDING");
                    withdrawals.notify(
                            c.row,
                            "EVIDENCE:" + evidenceId,
                            "提现付款依据待复核",
                            "原出款已登记依据，需另一名管理员复核；本次登记不改变资金。",
                            true);
                    return result;
                });
    }

    public MerchantWithdrawReviewResult verify(
            Long actor, Long id, Long evidenceId, MerchantPayoutVerifyDTO dto) {
        return tx.execute(
                t -> {
                    Context c = lock(actor, id);
                    var e = lockedEvidence(id, evidenceId);
                    require(
                            dto.getAccept() != null
                                    && dto.getExpectedEvidenceVersion() != null
                                    && dto.getExpectedEvidenceVersion() >= 0,
                            "复核结论与证据版本不能为空");
                    var identity =
                            Arrays.asList(
                                    evidenceId,
                                    dto.getAccept(),
                                    dto.getExpectedEvidenceVersion(),
                                    e.get("claim"),
                                    e.get("channel_result"),
                                    e.get("channel"),
                                    e.get("payer_account_ref"),
                                    e.get("channel_transaction_no"),
                                    e.get("amount_cents"),
                                    e.get("currency"),
                                    e.get("recipient_digest"),
                                    Objects.toString(e.get("paid_time"), ""),
                                    e.get("source_ref"),
                                    e.get("registered_by"));
                    String digest = digest(c, actor, "VERIFY_EVIDENCE", dto, identity);
                    var replay = withdrawals.replay(dto.getRequestNo().trim(), digest);
                    if (replay != null) return replay;
                    expected(c, dto);
                    require(
                            !Objects.equals(actor, longOrNull(e.get("registered_by"))),
                            "证据登记人不能复核自己的证据");
                    require(
                            "PENDING".equals(e.get("verdict"))
                                    && number(e, "row_version") == dto.getExpectedEvidenceVersion(),
                            "证据已复核或版本失效");
                    String verdict = "REJECTED";
                    boolean changedToUnknown = false;
                    if (dto.getAccept()) {
                        String conflict = mismatch(c, e);
                        if (TERMINAL.contains(state(c))) conflict = "原出款已关闭，相反或新增依据须单独核账";
                        else if (openExceptions(id) > 0) conflict = "原出款已有未解决异常，不能普通确认或释放";
                        if (conflict != null) {
                            verdict = "CONFLICT";
                            exception(c, evidenceId, actor, conflict);
                            markEvidence(e, actor, verdict, dto.getReason(), null);
                        } else {
                            require(
                                    Set.of("PROCESSING", "UNKNOWN").contains(state(c)),
                                    "原出款尚未开始办理");
                            requireNoPendingConflictingEvidence(id, e);
                            String paymentIdentity =
                                    "SUCCESS".equals(e.get("claim"))
                                            ? withdrawals.hash(
                                                    List.of(
                                                            e.get("channel"),
                                                            e.get("payer_account_ref"),
                                                            e.get("channel_transaction_no")))
                                            : null;
                            var reservation =
                                    paymentIdentity != null
                                                    && paymentRegistry != null
                                                    && paymentRegistry.ready()
                                            ? paymentRegistry.reserve(
                                                    paymentIdentity,
                                                    id,
                                                    "PAYOUT",
                                                    evidenceId,
                                                    actor)
                                            : null;
                            try {
                                if (reservation
                                        == MerchantWithdrawPaymentRegistry.Reservation.CONFLICT)
                                    throw new org.springframework.dao.DuplicateKeyException(
                                            "Payment identity already accepted");
                                markEvidence(
                                        e, actor, "ACCEPTED", dto.getReason(), paymentIdentity);
                                verdict = "ACCEPTED";
                            } catch (org.springframework.dao.DuplicateKeyException ex) {
                                if (reservation
                                        == MerchantWithdrawPaymentRegistry.Reservation.INSERTED)
                                    paymentRegistry.undoInserted(
                                            paymentIdentity, id, "PAYOUT", evidenceId);
                                verdict = "CONFLICT";
                                exception(c, evidenceId, actor, "此渠道付款流水已被其他提现采信");
                                markEvidence(e, actor, verdict, dto.getReason(), null);
                            }
                            if (verdict.equals("ACCEPTED")) {
                                switch ((String) e.get("claim")) {
                                    case "SUCCESS" -> succeed(c, e, actor);
                                    case "FAILURE" -> {
                                        release(c, "FAILED");
                                        c.p.put("confirmed_by", actor);
                                        c.p.put("confirmed_time", now());
                                    }
                                    case "UNKNOWN" -> {
                                        changedToUnknown = !state(c).equals("UNKNOWN");
                                        unknown(c, dto.getReason());
                                    }
                                    default ->
                                            throw new IllegalStateException(
                                                    "Invalid evidence claim");
                                }
                            }
                        }
                    } else markEvidence(e, actor, verdict, dto.getReason(), null);
                    var result =
                            finish(c, actor, "VERIFY_EVIDENCE", dto, digest, evidenceId, verdict);
                    if (verdict.equals("ACCEPTED") && TERMINAL.contains(state(c)))
                        notifyTerminal(c, state(c));
                    else if (changedToUnknown) notifyUnknown(c);
                    return result;
                });
    }

    public MerchantPayoutDetailVO detail(Long actor, Long id) {
        requireReady(actor);
        return reads.execute(
                t -> {
                    List<MerchantWithdraw> rows =
                            jdbc.query(
                                    "SELECT * FROM merchant_withdraw WHERE id=?",
                                    new BeanPropertyRowMapper<>(MerchantWithdraw.class),
                                    id);
                    require(!rows.isEmpty(), "提现申请不存在");
                    MerchantWithdraw row = rows.getFirst();
                    List<Map<String, Object>> payouts =
                            jdbc.queryForList(
                                    "SELECT * FROM merchant_withdraw_payout WHERE withdraw_id=?",
                                    id);
                    require(!payouts.isEmpty(), "该申请没有新版出款单");
                    var p = payouts.getFirst();
                    var view = new MerchantWithdrawVO();
                    view.setId(id);
                    view.setMerchantId(row.getMerchantId());
                    view.setAmount(row.getAmount());
                    view.setStatus(row.getStatus());
                    view.setAccountName(row.getAccountName());
                    view.setAccountNo(row.getAccountNo());
                    view.setBankName(row.getBankName());
                    view.setCreateTime(row.getCreateTime());
                    withdrawals.enrich(view);
                    long anomalies = openExceptions(id);
                    List<String> allowed = new ArrayList<>();
                    boolean own = Objects.equals(actor, longOrNull(p.get("handler_id")));
                    String state = (String) p.get("status");
                    if (state.equals("READY")) {
                        if (p.get("handler_id") == null) allowed.add("claim");
                        if (own) {
                            allowed.add("release");
                            allowed.add("recipient");
                            if (properties.startEnabled()
                                    && anomalies == 0
                                    && !restricted(row.getMerchantId())) allowed.add("start");
                        }
                        if (anomalies == 0) allowed.add("cancel-before-start");
                    } else if (!TERMINAL.contains(state)) {
                        if (own) allowed.addAll(List.of("recipient", "mark-unknown", "evidence"));
                        else allowed.add("takeover");
                    } else allowed.add("evidence");
                    List<Map<String, Object>> facts =
                            jdbc.queryForList(
                                    "SELECT * FROM merchant_withdraw_evidence WHERE withdraw_id=? ORDER BY id DESC LIMIT 101",
                                    id);
                    List<MerchantPayoutDetailVO.Evidence> evidence =
                            facts.stream()
                                    .limit(100)
                                    .map(
                                            e ->
                                                    new MerchantPayoutDetailVO.Evidence(
                                                            number(e, "id"),
                                                            number(e, "row_version"),
                                                            (String) e.get("claim"),
                                                            (String) e.get("channel_result"),
                                                            (String) e.get("channel"),
                                                            (String) e.get("payer_account_ref"),
                                                            (String)
                                                                    e.get("channel_transaction_no"),
                                                            BigDecimal.valueOf(
                                                                    number(e, "amount_cents"), 2),
                                                            (String) e.get("currency"),
                                                            (String) e.get("recipient_digest"),
                                                            offset(e.get("paid_time")),
                                                            (String) e.get("source_ref"),
                                                            longOrNull(e.get("registered_by")),
                                                            longOrNull(e.get("verified_by")),
                                                            (String) e.get("verdict"),
                                                            (String) e.get("verdict_reason"),
                                                            "PENDING".equals(e.get("verdict"))
                                                                    && !Objects.equals(
                                                                            actor,
                                                                            longOrNull(
                                                                                    e.get(
                                                                                            "registered_by")))))
                                    .toList();
                    return new MerchantPayoutDetailVO(
                            view,
                            longOrNull(p.get("handler_id")),
                            (String) p.get("channel"),
                            (String) p.get("payer_account_ref"),
                            offset(p.get("started_time")),
                            offset(p.get("unknown_since")),
                            offset(p.get("confirmed_time")),
                            offset(p.get("paid_time")),
                            (String) p.get("hold_outcome"),
                            number(p, "offset_cents"),
                            number(p, "reserved_cents"),
                            anomalies,
                            List.copyOf(allowed),
                            properties.startEnabled() ? properties.payerAccounts() : Map.of(),
                            evidence,
                            facts.size() > 100,
                            now().atOffset(ZoneOffset.UTC));
                });
    }

    private record Context(MerchantWithdraw row, Map<String, Object> s, Map<String, Object> p) {}

    private Context lock(Long actor, Long id) {
        requireReady(actor);
        require(id != null && id > 0, "提现ID不合法");
        List<Long> located =
                jdbc.queryForList(
                        "SELECT merchant_id FROM merchant_withdraw WHERE id=?", Long.class, id);
        require(!located.isEmpty(), "提现申请不存在");
        withdrawals.lockAccount(located.getFirst());
        var row = withdrawals.lockedWithdraw(id);
        require(Objects.equals(row.getMerchantId(), located.getFirst()), "提现门店身份已变化");
        var s = withdrawals.protocol(id);
        require(s != null && "APPROVED".equals(row.getStatus()), "原申请尚未通过新版审核");
        var payouts =
                jdbc.queryForList(
                        "SELECT * FROM merchant_withdraw_payout WHERE withdraw_id=? FOR UPDATE",
                        id);
        require(!payouts.isEmpty(), "原出款单缺失");
        var p = payouts.getFirst();
        require(
                Objects.equals(longOrNull(p.get("merchant_id")), row.getMerchantId())
                        && number(s, "original_cents") == cents(row.getAmount()),
                "出款或原本金身份不一致");
        withdrawals.verifyOriginal(row, s);
        return new Context(row, s, p);
    }

    private String digest(
            Context c, Long actor, String action, MerchantPayoutActionDTO dto, Object extra) {
        MerchantWithdrawalCoordinator.requestNo(dto.getRequestNo());
        text(dto.getReason(), 200);
        text(dto.getPayoutNo(), 80);
        require(dto.getExpectedVersion() != null && dto.getExpectedVersion() >= 0, "出款预期版本不能为空");
        return withdrawals.hash(
                Arrays.asList(
                        action,
                        actor,
                        c.row.getId(),
                        dto.getPayoutNo(),
                        dto.getExpectedVersion(),
                        dto.getReason(),
                        dto.getChannel(),
                        dto.getPayerAccountRef(),
                        dto.getConfirmedNoExternalPayment(),
                        dto.getCheckedOriginalPayout(),
                        withdrawals.applicationIdentity(c.row),
                        extra));
    }

    private void expected(Context c, MerchantPayoutActionDTO dto) {
        require(Objects.equals(c.p.get("payout_no"), dto.getPayoutNo()), "必须沿用原出款号");
        require(version(c) == dto.getExpectedVersion(), "出款版本已变化，请刷新后处理");
    }

    private void handler(Context c, Long actor) {
        require(Objects.equals(longOrNull(c.p.get("handler_id")), actor), "仅当前经办人可执行此动作");
    }

    private void requireReady(Long actor) {
        require(ready, "出款 V24 迁移未完成");
        require(actor != null && actor > 0, "缺少认证管理员");
    }

    private void requireNoException(Context c) {
        require(openExceptions(c.row.getId()) == 0, "出款存在未解决异常，需单独核账");
    }

    private long openExceptions(Long id) {
        return jdbc.queryForObject(
                "SELECT COUNT(*) FROM merchant_withdraw_exception WHERE withdraw_id=? AND status='OPEN'",
                Long.class,
                id);
    }

    private boolean restricted(Long id) {
        return !jdbc.queryForList(
                        "SELECT merchant_id FROM merchant_withdraw_account_restriction WHERE merchant_id=? AND restricted=true",
                        Long.class,
                        id)
                .isEmpty();
    }

    private void exception(Context c, Long evidenceId, Long actor, String reason) {
        jdbc.update(
                "INSERT INTO merchant_withdraw_exception(withdraw_id,evidence_id,actor_id,reason,create_time) VALUES(?,?,?,?,UTC_TIMESTAMP(6))",
                c.row.getId(),
                evidenceId,
                actor,
                reason);
        if (paymentRegistry != null && paymentRegistry.ready())
            paymentRegistry.restrict(c.row.getMerchantId(), actor, reason, false);
        else
            jdbc.update(
                    """
                INSERT INTO merchant_withdraw_account_restriction(merchant_id,restricted,actor_id,reason,update_time)
                VALUES(?,true,?,?,UTC_TIMESTAMP(6)) ON DUPLICATE KEY UPDATE restricted=true,actor_id=?,reason=?,update_time=UTC_TIMESTAMP(6)
                """,
                    c.row.getMerchantId(),
                    actor,
                    reason,
                    actor,
                    reason);
        withdrawals.notify(
                c.row,
                "EXCEPTION:" + evidenceId + ":" + (version(c) + 1),
                "提现付款异常待核账",
                "原出款依据存在差异，保留账户核查限制。核查原付款及原证据，不重复付款或自动释放。",
                true);
    }

    private Map<String, Object> lockedEvidence(Long id, Long evidenceId) {
        var rows =
                jdbc.queryForList(
                        "SELECT * FROM merchant_withdraw_evidence WHERE id=? AND withdraw_id=? FOR UPDATE",
                        evidenceId,
                        id);
        require(!rows.isEmpty(), "原出款证据不存在");
        return rows.getFirst();
    }

    private void requireNoPendingConflictingEvidence(Long id, Map<String, Object> evidence) {
        if ("UNKNOWN".equals(evidence.get("claim"))) return;
        // 账户锁内先核清其他未决主张，不能只挑一份依据就结束出款；拒绝时保留原证据供独立复核。
        require(
                Boolean.FALSE.equals(
                        jdbc.queryForObject(
                                """
                SELECT EXISTS(SELECT 1 FROM merchant_withdraw_evidence
                  WHERE withdraw_id=? AND verdict='PENDING' AND id<>? AND claim<>?)
                """,
                                Boolean.class,
                                id,
                                evidence.get("id"),
                                evidence.get("claim"))),
                "原出款仍有不同结果主张的待复核依据，请先独立核清后确认终态");
    }

    private void markEvidence(
            Map<String, Object> e, Long actor, String verdict, String reason, String identity) {
        require(
                jdbc.update(
                                """
                UPDATE merchant_withdraw_evidence SET verified_by=?,verdict=?,verdict_reason=?,accepted_identity=?,
                  verified_time=UTC_TIMESTAMP(6),row_version=row_version+1 WHERE id=? AND row_version=? AND verdict='PENDING'
                """,
                                actor,
                                verdict,
                                reason,
                                identity,
                                e.get("id"),
                                e.get("row_version"))
                        == 1,
                "证据复核竞争");
    }

    private Object evidenceValues(MerchantPayoutEvidenceDTO d) {
        require(
                Set.of("SUCCESS", "FAILURE", "UNKNOWN")
                        .contains(Objects.toString(d.getClaim(), "")),
                "证据主张不合法");
        require(
                Set.of("PAID", "NOT_PAID", "UNKNOWN", "ACCEPTED", "PARTIAL_PAYMENT", "RETURNED")
                        .contains(Objects.toString(d.getChannelResult(), "")),
                "渠道结果事实不合法");
        text(d.getChannel(), 80);
        text(d.getPayerAccountRef(), 100);
        text(d.getSourceRef(), 200);
        cents(d.getAmount());
        require(
                d.getCurrency() != null
                        && d.getCurrency().matches("[A-Z]{3}")
                        && d.getRecipientDigest() != null
                        && d.getRecipientDigest().matches("[a-f0-9]{64}"),
                "币种或收款快照引用不合法");
        String transaction = normalizedTransaction(d.getChannelTransactionNo());
        return Arrays.asList(
                d.getClaim(),
                d.getChannelResult(),
                transaction,
                cents(d.getAmount()),
                d.getCurrency(),
                d.getRecipientDigest(),
                Objects.toString(paidTime(d), ""),
                d.getSourceRef());
    }

    private String mismatch(Context c, Map<String, Object> e) {
        if (!Objects.equals(e.get("payout_no"), c.p.get("payout_no"))) return "付款依据不属于原出款号";
        if (!Objects.equals(e.get("channel"), c.p.get("channel"))
                || !Objects.equals(e.get("payer_account_ref"), c.p.get("payer_account_ref")))
            return "付款依据渠道或付款账户与开始办理快照不匹配";
        if (number(e, "amount_cents") != number(c.s, "original_cents")
                || !"CNY".equals(e.get("currency"))
                || !recipientDigest(c.row).equals(e.get("recipient_digest")))
            return "金额、币种或收款快照不匹配，须异常核查";
        String claim = (String) e.get("claim"), outcome = (String) e.get("channel_result");
        if (claim.equals("SUCCESS")
                && (!outcome.equals("PAID")
                        || Objects.toString(e.get("channel_transaction_no"), "").isBlank()
                        || e.get("paid_time") == null
                        || local(e.get("paid_time")).isAfter(now())))
            return "成功依据必须是可核实的完整付款事实，受理回执或异常结果不能当作成功";
        if (claim.equals("FAILURE") && (!outcome.equals("NOT_PAID") || e.get("paid_time") != null))
            return "确定失败依据必须确认未付款，不能用未知或已发生付款释放占用";
        if (claim.equals("UNKNOWN") && !Set.of("UNKNOWN", "ACCEPTED").contains(outcome))
            return "未知主张与渠道事实冲突，须异常核查";
        return null;
    }

    private void held(Context c) {
        withdrawals.requireLedger();
        require(
                "HELD".equals(c.p.get("hold_outcome"))
                        && number(c.s, "hold_cents") == number(c.s, "original_cents"),
                "本单占用已消费或释放");
        withdrawals.verifyAllocation(c.row.getMerchantId());
    }

    private void succeed(Context c, Map<String, Object> e, Long actor) {
        held(c);
        require(
                accounts.confirmWithdraw(c.row.getMerchantId(), c.row.getAmount()) == 1,
                "提现冻结金额不足");
        String key =
                "LEGACY_UNPAID".equals(c.s.get("origin_type"))
                        ? "WITHDRAW_PAYOUT_SUCCESS_" + c.row.getId()
                        : "WITHDRAW_SUCCESS_" + c.row.getId();
        withdrawals.record(
                c.row, "WITHDRAW_SUCCESS", c.row.getAmount().negate(), key, "实际付款已由独立管理员复核（V2）");
        c.s.put("hold_cents", 0L);
        c.p.put("hold_outcome", "CONSUMED");
        transition(c, "SUCCEEDED");
        c.p.put("confirmed_by", actor);
        c.p.put("confirmed_time", now());
        c.p.put("paid_time", e.get("paid_time"));
    }

    private void release(Context c, String target) {
        held(c);
        String type = target.equals("FAILED") ? "WITHDRAW_FAILED" : "WITHDRAW_CANCELLED";
        var amounts =
                withdrawals.releaseFunds(
                        c.row,
                        type,
                        type + "_" + c.row.getId(),
                        target.equals("FAILED") ? "实际出款确定失败，独立复核后释放" : "确认未开始且未外部付款，终止出款授权");
        c.s.put("hold_cents", 0L);
        c.p.put("hold_outcome", "RELEASED");
        c.p.put("offset_cents", amounts.offsetCents());
        c.p.put("reserved_cents", amounts.reservedCents());
        transition(c, target);
    }

    private void unknown(Context c, String reason) {
        if (c.p.get("unknown_since") == null) c.p.put("unknown_since", now());
        transition(c, "UNKNOWN");
        c.p.put("unknown_reason", reason);
    }

    private void transition(Context c, String target) {
        if (!state(c).equals(target))
            c.p.put("status_since", target.equals("UNKNOWN") ? c.p.get("unknown_since") : now());
        c.p.put("status", target);
    }

    private MerchantWithdrawReviewResult finish(
            Context c,
            Long actor,
            String action,
            MerchantPayoutActionDTO dto,
            String digest,
            Long evidenceId,
            String verdict) {
        var p = c.p;
        long before = version(c);
        require(
                jdbc.update(
                                """
                UPDATE merchant_withdraw_payout SET status=?,handler_id=?,started_time=?,unknown_since=?,unknown_reason=?,channel=?,payer_account_ref=?,
                  confirmed_by=?,confirmed_time=?,paid_time=?,hold_outcome=?,offset_cents=?,reserved_cents=?,status_since=?,row_version=row_version+1,
                  update_time=UTC_TIMESTAMP(6) WHERE id=? AND row_version=?
                """,
                                p.get("status"),
                                p.get("handler_id"),
                                p.get("started_time"),
                                p.get("unknown_since"),
                                p.get("unknown_reason"),
                                p.get("channel"),
                                p.get("payer_account_ref"),
                                p.get("confirmed_by"),
                                p.get("confirmed_time"),
                                p.get("paid_time"),
                                p.get("hold_outcome"),
                                p.get("offset_cents"),
                                p.get("reserved_cents"),
                                p.get("status_since"),
                                p.get("id"),
                                p.get("row_version"))
                        == 1,
                "出款状态竞争");
        require(
                jdbc.update(
                                "UPDATE merchant_withdraw_protocol SET row_version=row_version+1,hold_cents=?,update_time=UTC_TIMESTAMP(6) WHERE withdraw_id=? AND row_version=?",
                                c.s.get("hold_cents"),
                                c.row.getId(),
                                before)
                        == 1,
                "提现版本竞争");
        if (state(c).equals("UNKNOWN")) withdrawals.captureReminder(c.row.getId());
        var result = result(c, before + 1, evidenceId, verdict);
        withdrawals.action(
                c.row.getId(),
                dto.getRequestNo().trim(),
                digest,
                actor,
                action,
                before,
                before + 1,
                dto.getReason(),
                result,
                evidenceId);
        return result;
    }

    private MerchantWithdrawReviewResult result(
            Context c, long version, Long evidenceId, String verdict) {
        return new MerchantWithdrawReviewResult(
                c.row.getId(),
                2,
                version,
                c.row.getStatus(),
                (String) c.p.get("payout_no"),
                state(c),
                longOrNull(c.p.get("handler_id")),
                evidenceId,
                verdict,
                (String) c.p.get("hold_outcome"),
                number(c.p, "offset_cents"),
                number(c.p, "reserved_cents"));
    }

    private void notifyTerminal(Context c, String state) {
        withdrawals.notify(
                c.row,
                "PAYOUT_" + state,
                state.equals("SUCCEEDED") ? "提现付款已确认" : "提现出款已关闭",
                state.equals("SUCCEEDED") ? "原提现本金已确认付款并完成内部记账。" : "原出款已关闭；释放金额按追偿抵扣及待恢复资金规则处理。",
                false);
    }

    private void notifyUnknown(Context c) {
        withdrawals.notify(
                c.row,
                "PAYOUT_UNKNOWN:" + (version(c) + 1),
                "提现付款结果待核实",
                "请继续核查原出款，资金仍冻结，不重新付款。",
                false);
    }

    private String recipientDigest(MerchantWithdraw row) {
        return withdrawals.hash(
                List.of(row.getAccountName(), row.getAccountNo(), row.getBankName()));
    }

    private LocalDateTime now() {
        return jdbc.queryForObject("SELECT UTC_TIMESTAMP(6)", LocalDateTime.class);
    }

    private static LocalDateTime paidTime(MerchantPayoutEvidenceDTO d) {
        return d.getPaidTime() == null
                ? null
                : d.getPaidTime()
                        .withOffsetSameInstant(ZoneOffset.UTC)
                        .toLocalDateTime()
                        .withNano(d.getPaidTime().getNano() / 1000 * 1000);
    }

    private static LocalDateTime local(Object value) {
        return value instanceof LocalDateTime t
                ? t
                : ((java.sql.Timestamp) value).toLocalDateTime();
    }

    private static OffsetDateTime offset(Object value) {
        return value == null ? null : local(value).atOffset(ZoneOffset.UTC);
    }

    private static String normalizedTransaction(String value) {
        if (value == null) return "";
        require(value.trim().length() <= 150, "渠道流水引用超长");
        return value.trim();
    }

    private static long cents(BigDecimal value) {
        require(
                value != null
                        && value.signum() >= 0
                        && value.compareTo(new BigDecimal("99999999.99")) <= 0,
                "证据金额不合法");
        try {
            return value.setScale(2, RoundingMode.UNNECESSARY).movePointRight(2).longValueExact();
        } catch (ArithmeticException ex) {
            throw new BusinessException(409, "金额必须精确到分");
        }
    }

    private static String text(String value, int length) {
        require(value != null && !value.isBlank() && value.length() <= length, "必填出款信息缺失或超长");
        return value;
    }

    private static Long longOrNull(Object value) {
        return value == null ? null : ((Number) value).longValue();
    }

    private static long number(Map<String, Object> value, String key) {
        return ((Number) value.get(key)).longValue();
    }

    private static String state(Context c) {
        return (String) c.p.get("status");
    }

    private static long version(Context c) {
        return number(c.s, "row_version");
    }

    private static void require(boolean valid, String message) {
        if (!valid) throw new BusinessException(409, message);
    }
}
