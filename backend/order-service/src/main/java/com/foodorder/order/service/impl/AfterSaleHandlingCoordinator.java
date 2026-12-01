package com.foodorder.order.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.foodorder.common.exception.BusinessException;
import com.foodorder.order.config.AfterSaleHandlingCapabilities;
import com.foodorder.order.config.AfterSaleHandlingProperties;
import com.foodorder.order.entity.OrderAfterSale;
import com.foodorder.order.entity.OrderAfterSaleAccount;
import com.foodorder.order.entity.OrderAfterSaleAction;
import com.foodorder.order.entity.OrderFulfillment;
import com.foodorder.order.mapper.OrderAfterSaleAccountMapper;
import com.foodorder.order.mapper.OrderAfterSaleActionMapper;
import com.foodorder.order.mapper.OrderAfterSaleMapper;
import com.foodorder.order.mapper.OrderFulfillmentMapper;
import com.foodorder.order.mapper.OrderMapper;
import com.foodorder.order.vo.AfterSaleActionVO;
import com.foodorder.order.vo.AfterSaleHandlingVO;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.Objects;

/** 所有调用者先锁订单、履约、售后账户、售后单，再锁处理行；远程通知在锁外。 */
@Service
public class AfterSaleHandlingCoordinator {
    private static final ObjectMapper JSON = new ObjectMapper();
    private final JdbcTemplate jdbc;
    private final AfterSaleHandlingProperties properties;
    private final boolean ready;
    private final Clock clock;
    private final TransactionTemplate transactions;
    private final OrderMapper orders;
    private final OrderFulfillmentMapper fulfillment;
    private final OrderAfterSaleAccountMapper accounts;
    private final OrderAfterSaleMapper sales;
    private final OrderAfterSaleActionMapper actions;

    public AfterSaleHandlingCoordinator(
            JdbcTemplate jdbc,
            AfterSaleHandlingProperties properties,
            AfterSaleHandlingCapabilities capabilities,
            Clock clock,
            PlatformTransactionManager manager,
            OrderMapper orders,
            OrderFulfillmentMapper fulfillment,
            OrderAfterSaleAccountMapper accounts,
            OrderAfterSaleMapper sales,
            OrderAfterSaleActionMapper actions) {
        this.jdbc = jdbc;
        this.properties = properties;
        this.ready = capabilities.ready();
        this.clock = clock;
        this.transactions = new TransactionTemplate(manager);
        this.orders = orders;
        this.fulfillment = fulfillment;
        this.accounts = accounts;
        this.sales = sales;
        this.actions = actions;
    }

    public boolean enrollmentEnabled() {
        return ready && properties.enrollmentEnabled();
    }

    public boolean adoptionEnabled() {
        return ready && properties.historicalAdoptionEnabled();
    }

    public boolean workbenchEnabled() {
        return ready && properties.workbenchEnabled();
    }

    public LocalDateTime now() {
        return LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
    }

    public Handling find(Long saleId, boolean lock) {
        if (!ready) return null;
        var rows =
                jdbc.query(
                        "SELECT * FROM order_after_sale_handling WHERE after_sale_id=?"
                                + (lock ? " FOR UPDATE" : ""),
                        (rs, n) -> read(rs),
                        saleId);
        return rows.isEmpty() ? null : rows.getFirst();
    }

    public void enroll(
            OrderAfterSale sale, OrderFulfillment state, LocalDateTime acceptedUtc, String source) {
        LocalDateTime basis =
                "PICKUP".equals(state.getFulfillmentMode())
                        ? state.getPickedUpTime()
                        : state.getDeliveredTime();
        if (basis != null)
            basis =
                    LocalDateTime.ofInstant(
                            basis.atZone(clock.getZone()).toInstant(), ZoneOffset.UTC);
        jdbc.update(
                """
                INSERT INTO order_after_sale_handling(after_sale_id,order_id,rule_version,accepted_time,application_window_start,
                    merchant_remind_at,merchant_reply_due_at,arbitration_seconds,platform_reminder_seconds,adopted_at,adoption_source,support_url)
                VALUES(?,?,?,?,?,?,?,?,?,?,?,?)
                """,
                sale.getId(),
                sale.getOrderId(),
                properties.ruleVersion(),
                acceptedUtc,
                basis,
                acceptedUtc.plus(properties.merchantReminder()),
                acceptedUtc.plus(properties.merchantReply()),
                properties.arbitration().getSeconds(),
                properties.platformReminder().getSeconds(),
                now(),
                source,
                properties.supportUrl());
        if ("ARBITRATING".equals(sale.getStatus())) enterPlatform(sale, "HISTORICAL_ADOPTION");
        if ("REJECTED".equals(sale.getStatus())) rejected(sale);
    }

    public void requireVersion(Handling row, Long expected) {
        if (row != null)
            require(expected != null && expected.equals(row.version()), "售后处理责任已变化，请刷新后操作");
    }

    public void historicalRejection(Long id, LocalDateTime rejectedUtc) {
        jdbc.update(
                "UPDATE order_after_sale_handling SET rejected_time=? WHERE after_sale_id=?",
                rejectedUtc,
                id);
    }

    public void requireArbitration(Handling row) {
        require(row.rejectedAt() != null, "原拒绝事实尚未确认，请联系平台核查");
        require(
                row.arbitrationDueAt() == null || !now().isAfter(row.arbitrationDueAt()),
                "原申请仲裁期限已过，请联系人工客服");
    }

    public void requireClaim(Handling row, Long actorId) {
        require(Objects.equals(row.claimedBy(), actorId), "请先认领该售后；当前处理责任已变化");
    }

    public void afterAction(OrderAfterSale sale, String action) {
        if (find(sale.getId(), false) == null) return;
        if ("ARBITRATE".equals(action)) enterPlatform(sale, "USER_ARBITRATION");
        else if ("REJECT".equals(action) && "REJECTED".equals(sale.getStatus())) rejected(sale);
        else
            jdbc.update(
                    "UPDATE order_after_sale_handling SET handling_version=handling_version+1,claimed_by=NULL,claimed_at=NULL WHERE after_sale_id=?",
                    sale.getId());
    }

    private void rejected(OrderAfterSale sale) {
        jdbc.update(
                "UPDATE order_after_sale_handling SET handling_version=handling_version+1,rejected_time=?,claimed_by=NULL,claimed_at=NULL WHERE after_sale_id=?",
                now(),
                sale.getId());
        notice(
                sale,
                "REJECTED",
                "USER",
                sale.getUserId(),
                "售后申请被拒绝",
                sale.getDecisionReason() + "。可从原订单申请平台仲裁。");
    }

    private void enterPlatform(OrderAfterSale sale, String reason) {
        var row = find(sale.getId(), false);
        jdbc.update(
                """
                UPDATE order_after_sale_handling SET handling_version=handling_version+1,platform_entered_at=COALESCE(platform_entered_at,?),
                    platform_remind_at=COALESCE(platform_remind_at,?),escalation_reason=?,claimed_by=NULL,claimed_at=NULL WHERE after_sale_id=?
                """,
                now(),
                now().plusSeconds(row.platformReminderSeconds()),
                reason,
                sale.getId());
        notice(
                sale,
                "PLATFORM_ENTERED",
                "ADMIN",
                0L,
                "售后待平台处理",
                "售后 " + sale.getAfterSaleNo() + " 已进入平台队列，请认领后处理。");
        notice(
                sale,
                "PLATFORM_ENTERED",
                "USER",
                sale.getUserId(),
                "售后已转平台处理",
                "原申请已进入平台处理队列，请在订单详情查看进度。");
    }

    public void changeClaim(Handling row, String action, Long actorId, String reason) {
        switch (action) {
            case "CLAIM" -> require(row.claimedBy() == null, "该售后已被其他管理员认领");
            case "RELEASE" -> requireClaim(row, actorId);
            case "TAKEOVER" -> {
                require(
                        row.claimedBy() != null && !row.claimedBy().equals(actorId),
                        "仅可接管其他管理员的认领");
                require(reason != null && !reason.isBlank(), "接管必须填写原因");
            }
            default -> throw new BusinessException(400, "处理动作不支持");
        }
        require(
                jdbc.update(
                                "UPDATE order_after_sale_handling SET handling_version=handling_version+1,claimed_by=?,claimed_at=? WHERE after_sale_id=? AND handling_version=?",
                                "RELEASE".equals(action) ? null : actorId,
                                "RELEASE".equals(action) ? null : now(),
                                row.saleId(),
                                row.version())
                        == 1,
                "处理版本已变化，请刷新");
    }

    public AfterSaleHandlingVO view(Handling row) {
        if (row == null) return null;
        return new AfterSaleHandlingVO(
                row.version(),
                row.ruleVersion(),
                utc(row.acceptedAt()),
                utc(row.merchantReplyDueAt()),
                utc(row.arbitrationDueAt()),
                row.rejectedAt() != null && row.rejectionNotifiedAt() == null,
                utc(row.platformEnteredAt()),
                utc(row.platformRemindAt()),
                row.claimedBy(),
                row.escalationReason(),
                row.supportUrl());
    }

    private static OffsetDateTime utc(LocalDateTime value) {
        return value == null ? null : value.atOffset(ZoneOffset.UTC);
    }

    public int runTimers(int limit) {
        if (!ready) return 0;
        int bounded = Math.max(1, Math.min(100, limit));
        var candidates = new LinkedHashSet<Long>();
        if (properties.autoEscalationEnabled())
            candidates.addAll(
                    jdbc.queryForList(
                            """
                SELECT h.after_sale_id FROM order_after_sale_handling h JOIN order_after_sale s ON s.id=h.after_sale_id
                WHERE s.status='REQUESTED' AND h.merchant_reply_due_at<=? ORDER BY h.merchant_reply_due_at,h.after_sale_id LIMIT ?
                """,
                            Long.class,
                            now(),
                            bounded));
        candidates.addAll(
                jdbc.queryForList(
                        """
                SELECT h.after_sale_id FROM order_after_sale_handling h JOIN order_after_sale s ON s.id=h.after_sale_id
                WHERE s.status='REQUESTED' AND h.merchant_remind_at<=? AND NOT EXISTS
                (SELECT 1 FROM order_after_sale_handling_notice n WHERE n.after_sale_id=h.after_sale_id AND n.phase='MERCHANT_REMINDER')
                ORDER BY h.merchant_remind_at,h.after_sale_id LIMIT ?
                """,
                        Long.class,
                        now(),
                        bounded));
        candidates.addAll(
                jdbc.queryForList(
                        """
                SELECT h.after_sale_id FROM order_after_sale_handling h JOIN order_after_sale s ON s.id=h.after_sale_id
                WHERE s.status='ARBITRATING' AND h.platform_remind_at<=? AND NOT EXISTS
                (SELECT 1 FROM order_after_sale_handling_notice n WHERE n.after_sale_id=h.after_sale_id AND n.phase='PLATFORM_REMINDER')
                ORDER BY h.platform_remind_at,h.after_sale_id LIMIT ?
                """,
                        Long.class,
                        now(),
                        bounded));
        int count = 0;
        for (Long id : candidates) {
            try {
                count += transactions.execute(tx -> timer(id));
            } catch (RuntimeException failure) {
                org.slf4j.LoggerFactory.getLogger(getClass())
                        .warn(
                                "Handling timer pending: saleId={}, error={}",
                                id,
                                failure.getClass().getSimpleName());
            }
        }
        return count;
    }

    private int timer(Long id) {
        var prior = sales.selectById(id);
        if (prior == null) return 0;
        var account = lockAnchor(prior.getOrderId());
        var sale = sales.lock(id);
        var row = find(id, true);
        require(
                sale != null && row != null && Objects.equals(row.orderId(), sale.getOrderId()),
                "售后处理归属异常");
        if ("REQUESTED".equals(sale.getStatus())
                && properties.autoEscalationEnabled()
                && !now().isBefore(row.merchantReplyDueAt())) {
            require(Objects.equals(account.getActiveAfterSaleId(), id), "活动售后槽位异常");
            sale.setStatus("ARBITRATING");
            sale.setRowVersion(sale.getRowVersion() + 1);
            sale.setUpdateTime(LocalDateTime.ofInstant(clock.instant(), clock.getZone()));
            require(sales.updateById(sale) == 1, "售后升级保存失败");
            enterPlatform(sale, "MERCHANT_TIMEOUT");
            timerAudit(sale, account, "MERCHANT_TIMEOUT");
            return 1;
        }
        String phase =
                "REQUESTED".equals(sale.getStatus()) && !now().isBefore(row.merchantRemindAt())
                        ? "MERCHANT_REMINDER"
                        : "ARBITRATING".equals(sale.getStatus())
                                        && row.platformRemindAt() != null
                                        && !now().isBefore(row.platformRemindAt())
                                ? "PLATFORM_REMINDER"
                                : null;
        if (phase == null) return 0;
        boolean fresh =
                notice(
                        sale,
                        phase,
                        phase.startsWith("MERCHANT") ? "MERCHANT" : "ADMIN",
                        phase.startsWith("MERCHANT") ? sale.getMerchantId() : 0L,
                        "售后处理提醒",
                        "售后 " + sale.getAfterSaleNo() + " 尚待处理，请在售后工作台查看。");
        if (fresh) timerAudit(sale, account, phase);
        return fresh ? 1 : 0;
    }

    private OrderAfterSaleAccount lockAnchor(Long orderId) {
        require(orders.lockById(orderId) != null, "订单不存在");
        require(fulfillment.lock(orderId) != null, "履约事实缺失");
        var account = accounts.lock(orderId);
        require(account != null, "售后账户缺失");
        return account;
    }

    private void timerAudit(OrderAfterSale sale, OrderAfterSaleAccount account, String phase) {
        var row = find(sale.getId(), false);
        String key = key(sale.getAfterSaleNo() + ":" + row.ruleVersion() + ":" + phase);
        var audit = new OrderAfterSaleAction();
        audit.setOrderId(sale.getOrderId());
        audit.setAfterSaleId(sale.getId());
        audit.setActorType("SYSTEM");
        audit.setActorId(0L);
        audit.setAction(phase);
        audit.setRequestNo(key);
        audit.setRequestDigest(hash(key));
        audit.setResultJson(
                json(
                        new AfterSaleActionVO(
                                sale.getId(),
                                sale.getAfterSaleNo(),
                                sale.getStatus(),
                                sale.getRowVersion(),
                                account.getRowVersion(),
                                row.version())));
        audit.setCreateTime(LocalDateTime.ofInstant(clock.instant(), clock.getZone()));
        require(actions.insert(audit) == 1, "处理审计保存失败");
    }

    private boolean notice(
            OrderAfterSale sale,
            String phase,
            String type,
            Long receiverId,
            String title,
            String content) {
        var row = find(sale.getId(), false);
        String key =
                key(
                        sale.getAfterSaleNo()
                                + ":"
                                + row.ruleVersion()
                                + ":"
                                + phase
                                + ":"
                                + type
                                + ":"
                                + receiverId);
        // 存储参数不可变，重复阶段只回放原通知。
        if (jdbc.queryForObject(
                        "SELECT COUNT(*) FROM order_after_sale_handling_notice WHERE business_key=?",
                        Integer.class,
                        key)
                > 0) return false;
        return jdbc.update(
                        """
                INSERT INTO order_after_sale_handling_notice(after_sale_id,order_id,phase,receiver_type,receiver_id,merchant_id,business_key,payload_json)
                VALUES(?,?,?,?,?,?,?,?)
                """,
                        sale.getId(),
                        sale.getOrderId(),
                        phase,
                        type,
                        "MERCHANT".equals(type) ? 0L : receiverId,
                        "MERCHANT".equals(type) ? receiverId : null,
                        key,
                        json(new NoticePayload(title, content)))
                == 1;
    }

    public void confirmNotice(Long noticeId, String token, LocalDateTime channelAcceptedUtc) {
        var notices =
                jdbc.queryForList(
                        "SELECT order_id,after_sale_id FROM order_after_sale_handling_notice WHERE id=?",
                        noticeId);
        if (notices.isEmpty()) return;
        var prior = notices.getFirst();
        Long orderId = ((Number) prior.get("order_id")).longValue(),
                saleId = ((Number) prior.get("after_sale_id")).longValue();
        transactions.executeWithoutResult(
                tx -> {
                    lockAnchor(orderId);
                    var sale = sales.lock(saleId);
                    var row = find(saleId, true);
                    require(
                            sale != null
                                    && row != null
                                    && Objects.equals(sale.getOrderId(), orderId),
                            "通知归属异常");
                    var current =
                            jdbc.queryForList(
                                    "SELECT phase FROM order_after_sale_handling_notice WHERE id=? AND status='PROCESSING' AND claim_token=? FOR UPDATE",
                                    noticeId,
                                    token);
                    if (current.isEmpty()) return;
                    if ("REJECTED".equals(current.getFirst().get("phase"))) {
                        require(
                                channelAcceptedUtc != null
                                        && row.rejectedAt() != null
                                        && !channelAcceptedUtc.isBefore(
                                                row.rejectedAt().withNano(0)),
                                "拒绝通知起算事实未确认");
                        jdbc.update(
                                """
                        UPDATE order_after_sale_handling SET rejection_notified_at=?,arbitration_due_at=?,handling_version=handling_version+1
                        WHERE after_sale_id=? AND rejection_notified_at IS NULL
                        """,
                                channelAcceptedUtc,
                                channelAcceptedUtc.plusSeconds(row.arbitrationSeconds()),
                                saleId);
                    }
                    jdbc.update(
                            "UPDATE order_after_sale_handling_notice SET status='SUCCEEDED',claim_token=NULL,claim_until=NULL,confirmed_at=?,last_error=NULL WHERE id=? AND claim_token=?",
                            now(),
                            noticeId,
                            token);
                });
    }

    private static Handling read(ResultSet rs) throws SQLException {
        return new Handling(
                rs.getLong("after_sale_id"),
                rs.getLong("order_id"),
                rs.getLong("handling_version"),
                rs.getString("rule_version"),
                time(rs, "accepted_time"),
                time(rs, "merchant_remind_at"),
                time(rs, "merchant_reply_due_at"),
                rs.getLong("arbitration_seconds"),
                rs.getLong("platform_reminder_seconds"),
                time(rs, "rejected_time"),
                time(rs, "rejection_notified_at"),
                time(rs, "arbitration_due_at"),
                time(rs, "platform_entered_at"),
                time(rs, "platform_remind_at"),
                (Long) rs.getObject("claimed_by"),
                rs.getString("escalation_reason"),
                rs.getString("support_url"));
    }

    private static LocalDateTime time(ResultSet rs, String field) throws SQLException {
        var value = rs.getTimestamp(field);
        return value == null ? null : value.toLocalDateTime();
    }

    private static String key(String input) {
        return "ASH_" + hash(input).substring(0, 60);
    }

    private static String hash(String input) {
        try {
            return HexFormat.of()
                    .formatHex(
                            MessageDigest.getInstance("SHA-256")
                                    .digest(input.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private static String json(Object input) {
        try {
            return JSON.writeValueAsString(input);
        } catch (Exception invalid) {
            throw new BusinessException("处理参数无法保存");
        }
    }

    private static void require(boolean value, String message) {
        if (!value) throw new BusinessException(409, message);
    }

    public record NoticePayload(String title, String content) {}

    public record Handling(
            Long saleId,
            Long orderId,
            Long version,
            String ruleVersion,
            LocalDateTime acceptedAt,
            LocalDateTime merchantRemindAt,
            LocalDateTime merchantReplyDueAt,
            long arbitrationSeconds,
            long platformReminderSeconds,
            LocalDateTime rejectedAt,
            LocalDateTime rejectionNotifiedAt,
            LocalDateTime arbitrationDueAt,
            LocalDateTime platformEnteredAt,
            LocalDateTime platformRemindAt,
            Long claimedBy,
            String escalationReason,
            String supportUrl) {}
}
