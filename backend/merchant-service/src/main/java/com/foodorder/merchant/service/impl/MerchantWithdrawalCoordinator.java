package com.foodorder.merchant.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.foodorder.common.exception.BusinessException;
import com.foodorder.merchant.client.dto.NotificationCreateDTO;
import com.foodorder.merchant.config.MerchantWithdrawalCapabilities;
import com.foodorder.merchant.config.MerchantWithdrawalProperties;
import com.foodorder.merchant.dto.MerchantWithdrawApplyDTO;
import com.foodorder.merchant.dto.MerchantWithdrawReviewDTO;
import com.foodorder.merchant.entity.Merchant;
import com.foodorder.merchant.entity.MerchantSettlementRecord;
import com.foodorder.merchant.entity.MerchantWithdraw;
import com.foodorder.merchant.mapper.MerchantAccountMapper;
import com.foodorder.merchant.mapper.MerchantMapper;
import com.foodorder.merchant.mapper.MerchantSettlementRecordMapper;
import com.foodorder.merchant.mapper.MerchantWithdrawMapper;
import com.foodorder.merchant.vo.MerchantWithdrawReviewResult;
import com.foodorder.merchant.vo.MerchantWithdrawVO;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.BeanPropertyRowMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/** V2 申请与审核。账户锁始终先于提现、协议、出款与动作锁；审批不记出款流水。 */
@Service
public class MerchantWithdrawalCoordinator {
    private static final String RULE =
            "{\"version\":\"WITHDRAW_MANUAL_CNY_FULL_DUAL_V1\",\"currency\":\"CNY\",\"fullPrincipal\":true,\"independentVerifier\":true}";
    private final JdbcTemplate jdbc;
    private final MerchantMapper merchants;
    private final MerchantAccountMapper accounts;
    private final MerchantWithdrawMapper withdraws;
    private final MerchantSettlementRecordMapper records;
    private final MerchantAfterSaleFundsService afterSale;
    private final MerchantFundLedgerService ledger;
    private final MerchantNotificationPublisher notifications;
    private final MerchantWithdrawalProperties properties;
    private final boolean ready;
    private final TransactionTemplate transactions;
    private final ObjectMapper json = new ObjectMapper();
    private final MerchantWithdrawPaymentRegistry paymentRegistry;
    private final MerchantWithdrawReminderService reminders;

    /** 保留原构造器给既有测试和直接调用方：不登记付款身份，也不捕获提醒时点。 */
    public MerchantWithdrawalCoordinator(
            JdbcTemplate jdbc,
            MerchantMapper merchants,
            MerchantAccountMapper accounts,
            MerchantWithdrawMapper withdraws,
            MerchantSettlementRecordMapper records,
            MerchantAfterSaleFundsService afterSale,
            MerchantFundLedgerService ledger,
            MerchantNotificationPublisher notifications,
            MerchantWithdrawalProperties properties,
            MerchantWithdrawalCapabilities capabilities,
            PlatformTransactionManager manager) {
        this(
                jdbc,
                merchants,
                accounts,
                withdraws,
                records,
                afterSale,
                ledger,
                notifications,
                properties,
                capabilities,
                manager,
                null,
                null);
    }

    @Autowired
    public MerchantWithdrawalCoordinator(
            JdbcTemplate jdbc,
            MerchantMapper merchants,
            MerchantAccountMapper accounts,
            MerchantWithdrawMapper withdraws,
            MerchantSettlementRecordMapper records,
            MerchantAfterSaleFundsService afterSale,
            MerchantFundLedgerService ledger,
            MerchantNotificationPublisher notifications,
            MerchantWithdrawalProperties properties,
            MerchantWithdrawalCapabilities capabilities,
            PlatformTransactionManager manager,
            MerchantWithdrawPaymentRegistry paymentRegistry,
            MerchantWithdrawReminderService reminders) {
        this.jdbc = jdbc;
        this.merchants = merchants;
        this.accounts = accounts;
        this.withdraws = withdraws;
        this.records = records;
        this.afterSale = afterSale;
        this.ledger = ledger;
        this.notifications = notifications;
        this.properties = properties;
        ready = capabilities.ready();
        if (properties.createEnabled() && !ledger.ready())
            throw new IllegalStateException(
                    "Merchant withdrawal creation requires the seven-pool ledger migration");
        transactions = new TransactionTemplate(manager);
        transactions.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        this.paymentRegistry = paymentRegistry;
        this.reminders = reminders;
    }

    void captureReminder(Long id) {
        if (reminders != null) reminders.captureCurrent(id);
    }

    /** null 表示交给 V1。已有 V2 请求在关闭新建或移除名单后仍按原事实回放。 */
    public MerchantWithdraw applyIfVersioned(
            Long actor, String requestNo, MerchantWithdrawApplyDTO dto) {
        if (!ready) return null;
        return transactions.execute(
                tx -> {
                    lockAccount(dto.getMerchantId());
                    owner(actor, dto.getMerchantId());
                    String key = requestNo(requestNo);
                    BigDecimal amount = amount(dto.getAmount());
                    MerchantWithdraw original =
                            withdraws.selectOne(
                                    new LambdaQueryWrapper<MerchantWithdraw>()
                                            .eq(
                                                    MerchantWithdraw::getMerchantId,
                                                    dto.getMerchantId())
                                            .eq(MerchantWithdraw::getRequestNo, key)
                                            .last("FOR UPDATE"));
                    if (original != null) {
                        Map<String, Object> protocol = protocol(original.getId());
                        if (protocol == null) return null;
                        boolean historical =
                                "LEGACY_PENDING".equals(protocol.get("origin_type"))
                                        || "LEGACY_UNPAID".equals(protocol.get("origin_type"));
                        // V1 没有原申请认证人事实。纳管记录以 0 明示未知，仍验证当前门店归属和原完整参数。
                        require(
                                protocol.get("apply_digest")
                                        .equals(
                                                applyDigest(
                                                        historical ? 0L : actor, key, dto, amount)),
                                "幂等请求号已用于其他提现申请或身份");
                        verifyOriginal(original, protocol);
                        // 申请接口回放原申请结果；后续审核状态从列表查询，不将重试变成新动作。
                        original.setStatus("PENDING");
                        original.setRejectReason(null);
                        original.setUpdateTime(original.getCreateTime());
                        return original;
                    }
                    requireUnrestricted(dto.getMerchantId());
                    if (!properties.selected(dto.getMerchantId())) return null;
                    require(properties.createEnabled(), "新版提现申请入口已关闭");
                    // V2 金额始终须有完整七池账本，不能以缺失账本降级成普通余额更新。
                    require(ledger.ready(), "新版提现需要完整七池账本迁移");
                    verifyAllocation(dto.getMerchantId());
                    require(
                            accounts.freezeForWithdraw(dto.getMerchantId(), amount) == 1,
                            "可提现余额不足");
                    MerchantWithdraw row = new MerchantWithdraw();
                    row.setMerchantId(dto.getMerchantId());
                    row.setRequestNo(key);
                    row.setAmount(amount);
                    row.setAccountName(text(dto.getAccountName(), 50));
                    row.setAccountNo(text(dto.getAccountNo(), 80));
                    row.setBankName(text(dto.getBankName(), 100));
                    row.setStatus("PENDING");
                    row.setCreateTime(LocalDateTime.now());
                    row.setUpdateTime(row.getCreateTime());
                    require(withdraws.insert(row) == 1, "提现申请保存失败");
                    long cents = amount.movePointRight(2).longValueExact();
                    jdbc.update(
                            """
                    INSERT INTO merchant_withdraw_protocol(withdraw_id,merchant_id,protocol_version,original_cents,hold_cents,
                      apply_actor_id,apply_digest,rule_snapshot,create_time,update_time)
                    VALUES(?,?,2,?,?,?,?,?,UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))
                    """,
                            row.getId(),
                            row.getMerchantId(),
                            cents,
                            cents,
                            actor,
                            applyDigest(actor, key, dto, amount),
                            RULE);
                    captureReminder(row.getId());
                    String recordKey = "WITHDRAW_APPLY_" + row.getId();
                    record(row, "WITHDRAW_APPLY", amount.negate(), recordKey, "商家申请提现（V2）");
                    MerchantWithdrawReviewResult result =
                            new MerchantWithdrawReviewResult(
                                    row.getId(), 2, 0, "PENDING", null, null);
                    // 申请请求号仍按原门店范围唯一；动作存储使用命名空间摘要，避免与管理员请求号相撞。
                    action(
                            row.getId(),
                            "apply:" + hash(List.of(row.getMerchantId(), key)),
                            applyDigest(actor, key, dto, amount),
                            actor,
                            "APPLY",
                            0,
                            0,
                            "商家申请提现",
                            result);
                    notify(row, "APPLY", "新的提现申请", "提现申请待审核，金额：" + amount + "元。", true);
                    return lockedWithdraw(row.getId());
                });
    }

    public MerchantWithdrawReviewResult reviewIfVersioned(
            Long actor, MerchantWithdrawReviewDTO dto, boolean approve) {
        if (!ready) return null;
        // 此读取只用于定位账户；授权、协议及状态必须在账户锁内重读。
        MerchantWithdraw location = withdraws.selectById(dto.getId());
        if (location == null) throw new BusinessException("提现申请不存在");
        return transactions.execute(
                tx -> {
                    lockAccount(location.getMerchantId());
                    MerchantWithdraw row = lockedWithdraw(dto.getId());
                    require(
                            Objects.equals(location.getMerchantId(), row.getMerchantId()),
                            "提现门店身份已变化");
                    Map<String, Object> protocol = protocol(row.getId());
                    if (protocol == null) return null;
                    require(actor != null && actor > 0, "缺少认证审核人");
                    String key = requestNo(dto.getRequestNo());
                    require(
                            dto.getExpectedVersion() != null && dto.getExpectedVersion() >= 0,
                            "新版提现需要预期版本，请升级客户端");
                    String reason = text(approve ? dto.getReason() : dto.getRejectReason(), 200);
                    String type = approve ? "APPROVE" : "REJECT";
                    long expected = dto.getExpectedVersion();
                    String digest =
                            hash(
                                    Arrays.asList(
                                            type,
                                            actor,
                                            row.getId(),
                                            expected,
                                            reason,
                                            applicationIdentity(row)));
                    MerchantWithdrawReviewResult replay = replay(key, digest);
                    if (replay != null) return replay;
                    long version = number(protocol, "row_version");
                    require(version == expected, "提现版本已变化，请刷新后处理");
                    require("PENDING".equals(row.getStatus()), "当前提现状态不可审核");
                    long cents = amount(row.getAmount()).movePointRight(2).longValueExact();
                    require(
                            number(protocol, "original_cents") == cents
                                    && number(protocol, "hold_cents") == cents,
                            "原申请本金或占用归属不一致");
                    verifyAllocation(row.getMerchantId());
                    verifyOriginal(row, protocol);
                    require(ledger.ready(), "新版提现需要完整七池账本迁移");
                    String status = approve ? "APPROVED" : "REJECTED";
                    require(
                            withdraws.updateStatusFromPending(
                                            row.getId(), status, approve ? null : reason)
                                    == 1,
                            "审核竞争，请刷新后处理");
                    String payoutNo = null;
                    if (approve) {
                        payoutNo = "MWP_" + UUID.randomUUID();
                        jdbc.update(
                                """
                        INSERT INTO merchant_withdraw_payout(withdraw_id,merchant_id,payout_no,status,status_since,create_time,update_time)
                        VALUES(?,?,?,'READY',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))
                        """,
                                row.getId(),
                                row.getMerchantId(),
                                payoutNo);
                    } else {
                        release(row);
                    }
                    require(
                            jdbc.update(
                                            """
                    UPDATE merchant_withdraw_protocol SET row_version=row_version+1,review_actor_id=?,review_time=UTC_TIMESTAMP(6),
                      review_reason=?,hold_cents=?,update_time=UTC_TIMESTAMP(6) WHERE withdraw_id=? AND row_version=?
                    """,
                                            actor,
                                            reason,
                                            approve ? cents : 0,
                                            row.getId(),
                                            expected)
                                    == 1,
                            "审核版本竞争");
                    if (approve) captureReminder(row.getId());
                    MerchantWithdrawReviewResult result =
                            new MerchantWithdrawReviewResult(
                                    row.getId(),
                                    2,
                                    version + 1,
                                    status,
                                    payoutNo,
                                    approve ? "READY" : null);
                    action(
                            row.getId(),
                            key,
                            digest,
                            actor,
                            type,
                            version,
                            version + 1,
                            reason,
                            result);
                    notify(
                            row,
                            type,
                            approve ? "提现审核通过，待办理出款" : "提现申请已驳回",
                            approve ? "审核已通过，提现资金仍冻结，实际付款尚未确认。" : "提现已驳回：" + reason,
                            false);
                    return result;
                });
    }

    /** 必须在旧入口已持有账户锁时调用，拒绝用旧审批方法消费 V2 占用。 */
    public void requireLegacy(Long id) {
        if (ready) require(protocol(id) == null, "新版提现需要请求号、预期版本和认证审核人，请升级客户端");
    }

    public void requireUnrestricted(Long merchantId) {
        if (!ready) return;
        List<Boolean> blocked =
                jdbc.queryForList(
                        "SELECT restricted FROM merchant_withdraw_account_restriction WHERE merchant_id=?",
                        Boolean.class,
                        merchantId);
        require(blocked.isEmpty() || !blocked.getFirst(), "提现账户处于人工核查限制，请先核账");
    }

    public void enrich(MerchantWithdrawVO view) {
        Map<String, Object> metadata = new HashMap<>();
        if (ready) {
            var rows =
                    jdbc.queryForList(
                            """
                    SELECT s.*,p.payout_no,p.status AS payout_status,p.started_time,p.unknown_since,p.confirmed_time,p.paid_time,
                      p.hold_outcome,p.offset_cents,p.reserved_cents FROM merchant_withdraw_protocol s
                    LEFT JOIN merchant_withdraw_payout p ON p.withdraw_id=s.withdraw_id WHERE s.withdraw_id=?
                    """,
                            view.getId());
            if (!rows.isEmpty()) metadata.putAll(rows.getFirst());
        }
        if (paymentRegistry != null && paymentRegistry.ready()) {
            var history =
                    jdbc.queryForList(
                            "SELECT conclusion,reclassified FROM merchant_withdraw_reconciliation WHERE withdraw_id=?",
                            view.getId());
            metadata.put(
                    "history_payment_status",
                    history.isEmpty() ? "UNVERIFIED" : history.getFirst().get("conclusion"));
            metadata.put(
                    "history_reclassified",
                    !history.isEmpty()
                            && Boolean.TRUE.equals(history.getFirst().get("reclassified")));
        }
        enrichJoined(view, metadata);
    }

    /** 列表直接传入同一快照的联接字段，避免逐单再次查询。 */
    public static void enrichJoined(MerchantWithdrawVO view, Map<String, Object> p) {
        view.setAccountNo(mask(view.getAccountNo()));
        view.setAccountName(maskName(view.getAccountName()));
        if (p.containsKey("history_payment_status")) {
            view.setHistoryPaymentStatus((String) p.get("history_payment_status"));
            Object adjusted = p.get("history_reclassified");
            view.setHistoryReclassified(
                    Boolean.TRUE.equals(adjusted)
                            || adjusted instanceof Number n && n.intValue() != 0);
        }
        view.setPaymentExplanation(
                "APPROVED".equals(view.getStatus())
                        ? switch (Objects.toString(view.getHistoryPaymentStatus(), "UNVERIFIED")) {
                            case "PAID" -> "历史外部付款已独立核实，未重复记账";
                            case "NOT_PAID" -> "历史未付款已独立核实，资金更正须受控核账";
                            case "DISCREPANCY" -> "历史外部付款存在差异，保留核查限制";
                            default -> "历史审核通过，付款待核实";
                        }
                        : "历史提现申请");
        if (p.get("withdraw_id") == null) return;
        view.setProtocolVersion(2);
        view.setVersion(number(p, "row_version"));
        view.setReviewActorId(
                p.get("review_actor_id") == null ? null : number(p, "review_actor_id"));
        view.setReviewTime(utc(p.get("review_time")));
        view.setReviewReason((String) p.get("review_reason"));
        view.setHeldAmount(BigDecimal.valueOf(number(p, "hold_cents"), 2));
        view.setPayoutNo((String) p.get("payout_no"));
        view.setPayoutStatus((String) p.get("payout_status"));
        view.setStartedTime(utc(p.get("started_time")));
        view.setUnknownSince(utc(p.get("unknown_since")));
        view.setConfirmedTime(utc(p.get("confirmed_time")));
        view.setPaidTime(utc(p.get("paid_time")));
        view.setHoldOutcome((String) p.get("hold_outcome"));
        view.setOffsetCents(p.get("offset_cents") == null ? null : number(p, "offset_cents"));
        view.setReservedCents(p.get("reserved_cents") == null ? null : number(p, "reserved_cents"));
        view.setPaymentExplanation(
                "APPROVED".equals(view.getStatus()) ? "审核通过；实际付款以独立出款结果为准" : "新版提现申请");
    }

    public MerchantWithdrawReviewResult findAction(Long actor, Long id, String requestNo) {
        require(actor != null && actor > 0, "缺少认证管理员");
        require(ready, "新版提现迁移未完成");
        List<String> results =
                jdbc.queryForList(
                        "SELECT result_json FROM merchant_withdraw_action WHERE withdraw_id=? AND request_no=?",
                        String.class,
                        id,
                        requestNo(requestNo));
        if (results.isEmpty()) throw new BusinessException(404, "动作请求不存在");
        return readResult(results.getFirst());
    }

    private void release(MerchantWithdraw row) {
        String key = "WITHDRAW_REJECT_" + row.getId();
        releaseFunds(row, "WITHDRAW_REJECT", key, "管理员驳回提现（V2）");
    }

    record ReleaseAmounts(long offsetCents, long reservedCents) {}

    void requireLedger() {
        require(ledger.ready(), "新版提现需要完整七池账本迁移");
    }

    ReleaseAmounts releaseFunds(MerchantWithdraw row, String type, String key, String remark) {
        requireLedger();
        BigDecimal principal = row.getAmount();
        require(accounts.releaseWithdraw(row.getMerchantId(), principal) == 1, "提现冻结金额不足");
        long withheld =
                afterSale.offsetDebtFromCredit(
                        row.getMerchantId(),
                        principal.movePointRight(2).longValueExact(),
                        "LEGACY_RECORD:" + key);
        if (withheld > 0)
            require(
                    accounts.deductReceivable(row.getMerchantId(), BigDecimal.valueOf(withheld, 2))
                            == 1,
                    "追偿抵扣失败");
        long reserved = ledger.reserved(row.getMerchantId(), "LEGACY_RECORD:" + key);
        require(withheld >= reserved, "资金保留与追偿抵扣不一致");
        // withheld 包含实际追偿抵扣和留待恢复的资金；不能标注为全额已清偿。
        record(row, type, principal.subtract(BigDecimal.valueOf(withheld, 2)), key, remark);
        return new ReleaseAmounts(withheld - reserved, reserved);
    }

    void verifyAllocation(Long merchantId) {
        Long attributed =
                jdbc.queryForObject(
                        """
                SELECT COALESCE(SUM(CASE WHEN s.withdraw_id IS NOT NULL THEN s.hold_cents
                  WHEN w.status='PENDING' THEN CAST(w.amount*100 AS SIGNED) ELSE 0 END),0)
                FROM merchant_withdraw w LEFT JOIN merchant_withdraw_protocol s ON s.withdraw_id=w.id
                WHERE w.merchant_id=?
                """,
                        Long.class,
                        merchantId);
        long frozen =
                accounts.selectByIdForUpdate(merchantId)
                        .getPendingBalance()
                        .movePointRight(2)
                        .longValueExact();
        require(attributed != null && attributed == frozen, "提现冻结与逐单占用不一致，需人工核查");
    }

    void record(MerchantWithdraw row, String type, BigDecimal change, String key, String remark) {
        MerchantSettlementRecord record = new MerchantSettlementRecord();
        record.setMerchantId(row.getMerchantId());
        record.setType(type);
        record.setAmount(change);
        record.setBalanceAfter(
                accounts.selectByIdForUpdate(row.getMerchantId()).getAvailableBalance());
        record.setBizType("WITHDRAW");
        record.setBizId(row.getId());
        record.setRequestNo(key);
        record.setRemark(remark);
        record.setCreateTime(LocalDateTime.now());
        require(records.insert(record) == 1, "提现资金流水保存失败");
        // 与原 insertRecord 一样只写一次七池流水，账期为实际本地记账时刻。
        afterSale.moneyLedger(row.getMerchantId(), "LEGACY_RECORD:" + key, type, null);
        ledger.annotateWithdrawal(
                row.getMerchantId(),
                "LEGACY_RECORD:" + key,
                row.getId(),
                Set.of("WITHDRAW_SUCCESS", "WITHDRAW_FAILED", "WITHDRAW_CANCELLED").contains(type));
    }

    void notify(MerchantWithdraw row, String type, String title, String content, boolean admin) {
        Merchant merchant = merchants.selectById(row.getMerchantId());
        require(merchant != null && merchant.getUserId() != null, "商家通知身份缺失");
        NotificationCreateDTO event = new NotificationCreateDTO();
        event.setRequestNo("withdraw-v2:" + row.getId() + ":" + type);
        event.setReceiverType(admin ? "ADMIN" : "MERCHANT");
        event.setReceiverId(admin ? null : merchant.getUserId());
        event.setCategory("WITHDRAW");
        event.setTitle(title);
        event.setContent(content);
        event.setBizType("WITHDRAW");
        event.setBizId(row.getId());
        event.setLevel("INFO");
        notifications.enqueue(event);
    }

    void lockAccount(Long merchantId) {
        lockAccount(merchantId, false);
    }

    void lockAccountForReconciliation(Long merchantId) {
        lockAccount(merchantId, true);
    }

    private void lockAccount(Long merchantId, boolean verifyCheckpoint) {
        require(merchantId != null && merchantId > 0, "商家ID不能为空");
        accounts.ensureExists(merchantId);
        require(accounts.selectByIdForUpdate(merchantId) != null, "商家账户不存在");
        if (verifyCheckpoint && ledger.ready())
            require(
                    jdbc.queryForObject(
                                            "SELECT COUNT(*) FROM merchant_fund_checkpoint WHERE merchant_id=?",
                                            Long.class,
                                            merchantId)
                                    > 0
                            || jdbc.queryForObject(
                                            "SELECT COUNT(*) FROM merchant_fund_ledger WHERE merchant_id=?",
                                            Long.class,
                                            merchantId)
                                    == 0,
                    "七池已有流水但缺少账户检查点，须先恢复核查");
        afterSale.beginLedger(merchantId);
    }

    private void owner(Long actor, Long merchantId) {
        require(actor != null && actor > 0, "缺少认证申请人");
        Merchant merchant = merchants.selectById(merchantId);
        require(
                merchant != null
                        && Objects.equals(merchant.getUserId(), actor)
                        && Objects.equals(merchant.getStatus(), 1),
                "店铺不存在或无权操作");
    }

    MerchantWithdraw lockedWithdraw(Long id) {
        List<MerchantWithdraw> found =
                jdbc.query(
                        "SELECT * FROM merchant_withdraw WHERE id=? FOR UPDATE",
                        new BeanPropertyRowMapper<>(MerchantWithdraw.class),
                        id);
        require(!found.isEmpty(), "提现申请不存在");
        return found.getFirst();
    }

    Map<String, Object> protocol(Long id) {
        List<Map<String, Object>> found =
                jdbc.queryForList(
                        "SELECT * FROM merchant_withdraw_protocol WHERE withdraw_id=? FOR UPDATE",
                        id);
        return found.isEmpty() ? null : found.getFirst();
    }

    MerchantWithdrawReviewResult replay(String request, String digest) {
        List<Map<String, Object>> previous =
                jdbc.queryForList(
                        "SELECT request_digest,result_json FROM merchant_withdraw_action WHERE request_no=? FOR UPDATE",
                        request);
        if (previous.isEmpty()) return null;
        require(previous.getFirst().get("request_digest").equals(digest), "动作请求号已被不同参数或身份使用");
        return readResult((String) previous.getFirst().get("result_json"));
    }

    private MerchantWithdrawReviewResult readResult(String raw) {
        try {
            return json.readValue(raw, MerchantWithdrawReviewResult.class);
        } catch (Exception ex) {
            throw new IllegalStateException("Invalid withdrawal action result", ex);
        }
    }

    void action(
            Long id,
            String request,
            String digest,
            Long actor,
            String type,
            long before,
            long after,
            String reason,
            MerchantWithdrawReviewResult result) {
        action(id, request, digest, actor, type, before, after, reason, result, null);
    }

    void action(
            Long id,
            String request,
            String digest,
            Long actor,
            String type,
            long before,
            long after,
            String reason,
            MerchantWithdrawReviewResult result,
            Long evidenceId) {
        try {
            jdbc.update(
                    """
                    INSERT INTO merchant_withdraw_action(withdraw_id,request_no,request_digest,actor_id,action_type,before_version,after_version,reason,result_json,evidence_id,create_time)
                    VALUES(?,?,?,?,?,?,?,?,?,?,UTC_TIMESTAMP(6))
                    """,
                    id,
                    request,
                    digest,
                    actor,
                    type,
                    before,
                    after,
                    reason,
                    json.writeValueAsString(result),
                    evidenceId);
        } catch (org.springframework.dao.DuplicateKeyException ex) {
            throw new BusinessException(409, "动作请求号已被其他动作使用");
        } catch (com.fasterxml.jackson.core.JsonProcessingException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private String applyDigest(
            Long actor, String key, MerchantWithdrawApplyDTO dto, BigDecimal amount) {
        return hash(
                Arrays.asList(
                        "APPLY",
                        actor,
                        dto.getMerchantId(),
                        key,
                        amount.movePointRight(2).longValueExact(),
                        text(dto.getAccountName(), 50),
                        text(dto.getAccountNo(), 80),
                        text(dto.getBankName(), 100)));
    }

    void verifyOriginal(MerchantWithdraw row, Map<String, Object> protocol) {
        MerchantWithdrawApplyDTO snapshot = new MerchantWithdrawApplyDTO();
        snapshot.setMerchantId(row.getMerchantId());
        snapshot.setAmount(row.getAmount());
        snapshot.setAccountName(row.getAccountName());
        snapshot.setAccountNo(row.getAccountNo());
        snapshot.setBankName(row.getBankName());
        require(
                protocol.get("apply_digest")
                        .equals(
                                applyDigest(
                                        number(protocol, "apply_actor_id"),
                                        row.getRequestNo(),
                                        snapshot,
                                        row.getAmount())),
                "提现本金或收款快照已变化，需人工核查");
    }

    void adoptProtocol(
            MerchantWithdraw row,
            Long actor,
            String origin,
            Long applyRecord,
            Long successRecord,
            Long successLedger,
            boolean approved) {
        MerchantWithdrawApplyDTO snapshot = new MerchantWithdrawApplyDTO();
        snapshot.setMerchantId(row.getMerchantId());
        snapshot.setAmount(row.getAmount());
        snapshot.setAccountName(row.getAccountName());
        snapshot.setAccountNo(row.getAccountNo());
        snapshot.setBankName(row.getBankName());
        long cents = row.getAmount().movePointRight(2).longValueExact();
        jdbc.update(
                """
                INSERT INTO merchant_withdraw_protocol(withdraw_id,merchant_id,protocol_version,row_version,original_cents,hold_cents,apply_actor_id,apply_digest,
                  rule_snapshot,origin_type,historical_apply_record_id,historical_success_record_id,historical_success_ledger_id,adopted_by,adopted_time,
                  create_time,update_time) VALUES(?,?,2,?, ?,?,0,?,?, ?,?,?,?,?,UTC_TIMESTAMP(6),UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))
                """,
                row.getId(),
                row.getMerchantId(),
                approved ? 1 : 0,
                cents,
                cents,
                applyDigest(0L, row.getRequestNo(), snapshot, row.getAmount()),
                RULE,
                origin,
                applyRecord,
                successRecord,
                successLedger,
                actor);
        captureReminder(row.getId());
    }

    List<Object> applicationIdentity(MerchantWithdraw row) {
        return Arrays.asList(
                row.getMerchantId(),
                row.getRequestNo(),
                row.getAmount().movePointRight(2).longValueExact(),
                row.getAccountName(),
                row.getAccountNo(),
                row.getBankName());
    }

    String hash(Object value) {
        try {
            return HexFormat.of()
                    .formatHex(
                            MessageDigest.getInstance("SHA-256")
                                    .digest(
                                            json.writeValueAsString(value)
                                                    .getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static long number(Map<String, Object> value, String key) {
        return ((Number) value.get(key)).longValue();
    }

    private static OffsetDateTime utc(Object value) {
        if (value == null) return null;
        return (value instanceof LocalDateTime t
                        ? t
                        : ((java.sql.Timestamp) value).toLocalDateTime())
                .atOffset(ZoneOffset.UTC);
    }

    static String requestNo(String value) {
        require(
                value != null && !value.isBlank() && value.trim().length() <= 80,
                "新版提现需要80字符以内的原请求号，请升级客户端");
        require(!value.trim().startsWith("apply:"), "动作请求号不能使用申请内部命名空间");
        return value.trim();
    }

    private static String text(String value, int max) {
        require(value != null && !value.isBlank() && value.length() <= max, "必填信息缺失或长度超限");
        return value;
    }

    private static BigDecimal amount(BigDecimal value) {
        require(
                value != null
                        && value.signum() > 0
                        && value.compareTo(new BigDecimal("99999999.99")) <= 0,
                "提现金额不合法");
        try {
            return value.setScale(2, RoundingMode.UNNECESSARY);
        } catch (ArithmeticException ex) {
            throw new BusinessException("金额最多保留2位小数");
        }
    }

    public static String mask(String value) {
        if (value == null || value.isEmpty()) return "";
        return "****" + (value.length() > 4 ? value.substring(value.length() - 4) : "");
    }

    public static String maskName(String value) {
        return value == null || value.isEmpty() ? "" : value.substring(0, 1) + "**";
    }

    private static void require(boolean value, String message) {
        if (!value) throw new BusinessException(409, message);
    }
}
