package com.foodorder.merchant.service.impl;

import com.foodorder.common.exception.BusinessException;
import com.foodorder.merchant.client.dto.NotificationCreateDTO;
import com.foodorder.merchant.config.MerchantWithdrawReminderProperties;
import com.foodorder.merchant.config.MerchantWithdrawalOperationsCapabilities;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.LongSupplier;

/** 每单每阶段一次固定截止事实。只写提醒与通知，不推进付款或资金状态。 */
@Service
@lombok.extern.slf4j.Slf4j
public class MerchantWithdrawReminderService {
    private final JdbcTemplate jdbc;
    private final MerchantNotificationPublisher notifications;
    private final MerchantWithdrawReminderProperties props;
    private final boolean ready;
    private final TransactionTemplate tx;
    private final LongSupplier nanoTime;
    private final java.util.concurrent.atomic.AtomicLong enrollmentCursor =
            new java.util.concurrent.atomic.AtomicLong();

    private record DueCursor(LocalDateTime time, long id) implements Comparable<DueCursor> {
        public int compareTo(DueCursor other) {
            int value = time.compareTo(other.time);
            return value == 0 ? Long.compare(id, other.id) : value;
        }
    }

    private final java.util.concurrent.atomic.AtomicReference<DueCursor> dueCursor =
            new java.util.concurrent.atomic.AtomicReference<>();

    @org.springframework.beans.factory.annotation.Autowired
    public MerchantWithdrawReminderService(
            JdbcTemplate source,
            MerchantNotificationPublisher notifications,
            MerchantWithdrawReminderProperties props,
            MerchantWithdrawalOperationsCapabilities capabilities,
            PlatformTransactionManager manager) {
        this(source, notifications, props, capabilities, manager, System::nanoTime);
    }

    MerchantWithdrawReminderService(
            JdbcTemplate source,
            MerchantNotificationPublisher notifications,
            MerchantWithdrawReminderProperties props,
            MerchantWithdrawalOperationsCapabilities capabilities,
            PlatformTransactionManager manager,
            LongSupplier nanoTime) {
        jdbc = new JdbcTemplate(Objects.requireNonNull(source.getDataSource()));
        jdbc.setQueryTimeout(2);
        this.notifications = notifications;
        this.props = props;
        ready = capabilities.ready();
        this.nanoTime = nanoTime;
        tx = new TransactionTemplate(manager);
        tx.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        tx.setTimeout(5);
    }

    /** 调用方已持有账户锚点；记录和原业务动作同事务。 */
    public void captureCurrent(Long id) {
        if (!ready || !props.enabled()) return;
        require(TransactionSynchronizationManager.isActualTransactionActive(), "提醒截止事实必须与原业务事务保存");
        var row = current(id, false);
        if (row == null || !props.merchantIds().contains(number(row, "merchant_id"))) return;
        String stage = stage(row);
        if (stage == null) return;
        String basisType;
        LocalDateTime basis;
        if (stage.equals("REVIEW")) {
            boolean old = "LEGACY_PENDING".equals(row.get("origin_type"));
            basisType = old ? "LEGACY_APPLICATION" : "PROTOCOL_CREATED";
            basis =
                    old
                            ? local(row.get("application_time"))
                                    .atZone(MerchantStatementService.ZONE)
                                    .withZoneSameInstant(ZoneOffset.UTC)
                                    .toLocalDateTime()
                            : local(row.get("protocol_time"));
        } else {
            basisType = stage.equals("READY") ? "PAYOUT_READY" : "FIRST_UNKNOWN";
            basis = local(row.get(stage.equals("READY") ? "status_since" : "unknown_since"));
        }
        long seconds = props.seconds(stage);
        jdbc.update(
                """
                INSERT INTO merchant_withdraw_reminder(withdraw_id,merchant_id,stage,basis_type,rule_version,after_seconds,basis_time,due_time,create_time)
                VALUES(?,?,?,?,?,?,?,?,UTC_TIMESTAMP(6)) ON DUPLICATE KEY UPDATE id=id
                """,
                id,
                row.get("merchant_id"),
                stage,
                basisType,
                props.ruleVersion(),
                seconds,
                basis,
                basis.plusSeconds(seconds));
    }

    /** 既有记录按明确范围有界登记；原开始时间取持久化事实，不取本次扫描或重启时间。 */
    public int tick(int limit) {
        if (!ready || !props.enabled()) return 0;
        require(limit > 0 && limit <= 500, "提现提醒扫描范围无效");
        long deadline = nanoTime.getAsLong() + props.batchDeadline().toNanos();
        long cursor = enrollmentCursor.get();
        var ids = new ArrayList<Object>(props.merchantIds());
        String scope = String.join(",", Collections.nCopies(ids.size(), "?"));
        ids.add(cursor);
        ids.add(limit);
        if (nanoTime.getAsLong() >= deadline) return 0;
        var missing =
                jdbc.queryForList(
                        """
                SELECT w.id FROM merchant_withdraw w JOIN merchant_withdraw_protocol s ON s.withdraw_id=w.id
                LEFT JOIN merchant_withdraw_payout p ON p.withdraw_id=w.id
                WHERE w.merchant_id IN (
                """
                                + scope
                                + """
                ) AND w.id>? AND (w.status='PENDING' OR p.status IN ('READY','UNKNOWN')) AND NOT EXISTS
                 (SELECT 1 FROM merchant_withdraw_reminder r WHERE r.withdraw_id=w.id AND r.stage=
                  CASE WHEN w.status='PENDING' THEN 'REVIEW' WHEN p.status='READY' THEN 'READY' ELSE 'UNKNOWN' END)
                ORDER BY w.id LIMIT ?
                """,
                        Long.class,
                        ids.toArray());
        if (missing.isEmpty()) enrollmentCursor.compareAndSet(cursor, 0);
        for (Long id : missing) {
            if (nanoTime.getAsLong() >= deadline) return 0;
            try {
                tx.executeWithoutResult(
                        t -> {
                            lockAccount(id);
                            if (current(id, true) != null) captureCurrent(id);
                        });
            } catch (RuntimeException ex) {
                log.warn(
                        "提现提醒截止登记失败，保留原记录等待重试，withdrawId={},errorType={}",
                        id,
                        ex.getClass().getSimpleName());
            } finally {
                enrollmentCursor.accumulateAndGet(id, Math::max);
            }
        }
        if (nanoTime.getAsLong() >= deadline) return 0;
        var position = dueCursor.get();
        var dueArgs = new ArrayList<Object>();
        String after = "";
        if (position != null) {
            after = " AND (due_time>? OR due_time=? AND id>?)";
            dueArgs.add(position.time);
            dueArgs.add(position.time);
            dueArgs.add(position.id);
        }
        dueArgs.add(limit);
        var due =
                jdbc.queryForList(
                        "SELECT id,withdraw_id,due_time FROM merchant_withdraw_reminder WHERE status='PENDING' AND due_time<=UTC_TIMESTAMP(6)"
                                + after
                                + " ORDER BY due_time,id LIMIT ?",
                        dueArgs.toArray());
        if (due.isEmpty()) dueCursor.compareAndSet(position, null);
        int enqueued = 0;
        for (var candidate : due) {
            if (nanoTime.getAsLong() >= deadline) break;
            try {
                if (Boolean.TRUE.equals(
                        tx.execute(
                                t ->
                                        dispatch(
                                                number(candidate, "id"),
                                                number(candidate, "withdraw_id"))))) enqueued++;
            } catch (RuntimeException ex) {
                log.warn(
                        "提现提醒保存失败，等待重试，reminderId={},errorType={}",
                        candidate.get("id"),
                        ex.getClass().getSimpleName());
            } finally {
                var visited =
                        new DueCursor(local(candidate.get("due_time")), number(candidate, "id"));
                dueCursor.updateAndGet(
                        previous ->
                                previous == null || visited.compareTo(previous) > 0
                                        ? visited
                                        : previous);
            }
        }
        return enqueued;
    }

    private boolean dispatch(Long reminderId, Long id) {
        lockAccount(id);
        var business = current(id, true);
        var rows =
                jdbc.queryForList(
                        "SELECT * FROM merchant_withdraw_reminder WHERE id=? AND withdraw_id=? FOR UPDATE",
                        reminderId,
                        id);
        if (rows.isEmpty()) return false;
        var r = rows.getFirst();
        LocalDateTime now = jdbc.queryForObject("SELECT UTC_TIMESTAMP(6)", LocalDateTime.class);
        if (!"PENDING".equals(r.get("status")) || local(r.get("due_time")).isAfter(now))
            return false;
        if (business != null)
            require(number(r, "merchant_id") == number(business, "merchant_id"), "提醒原门店身份已变化，须核查");
        String target = "OBSOLETE";
        if (business != null
                && number(r, "merchant_id") == number(business, "merchant_id")
                && Objects.equals(r.get("stage"), stage(business))) {
            var event = new NotificationCreateDTO();
            event.setRequestNo("withdraw-reminder:" + reminderId);
            event.setReceiverType("ADMIN");
            event.setCategory("WITHDRAW");
            event.setBizType("WITHDRAW");
            event.setBizId(id);
            event.setLevel("WARNING");
            String phase = (String) r.get("stage");
            event.setTitle(
                    switch (phase) {
                        case "REVIEW" -> "提现审核待处理";
                        case "READY" -> "提现出款待办理";
                        default -> "原提现付款结果仍待核实";
                    });
            event.setContent(
                    "原提现 "
                            + id
                            + " 已达到固定提醒时限。"
                            + (phase.equals("UNKNOWN")
                                    ? "继续核查原渠道及原出款；保留冻结，不重新付款。"
                                    : "请核对原记录并按允许动作处理；本次提醒不改变资金或付款状态。"));
            notifications.enqueue(event);
            target = "ENQUEUED";
        }
        require(
                jdbc.update(
                                "UPDATE merchant_withdraw_reminder SET status=?,row_version=row_version+1,processed_time=UTC_TIMESTAMP(6) WHERE id=? AND status='PENDING' AND row_version=?",
                                target,
                                reminderId,
                                r.get("row_version"))
                        == 1,
                "提醒状态竞争");
        return target.equals("ENQUEUED");
    }

    private void lockAccount(Long id) {
        var merchant =
                jdbc.queryForList(
                        "SELECT merchant_id FROM merchant_withdraw WHERE id=?", Long.class, id);
        require(!merchant.isEmpty(), "原提现不存在");
        require(
                !jdbc.queryForList(
                                "SELECT merchant_id FROM merchant_account WHERE merchant_id=? FOR UPDATE",
                                Long.class,
                                merchant.getFirst())
                        .isEmpty(),
                "原账户缺失，不能登记提醒");
    }

    private Map<String, Object> current(Long id, boolean lock) {
        var rows =
                jdbc.queryForList(
                        """
                SELECT w.id,w.merchant_id,w.status,w.create_time AS application_time,s.create_time AS protocol_time,s.origin_type,
                       p.status AS payout_status,p.status_since,p.unknown_since FROM merchant_withdraw w
                JOIN merchant_withdraw_protocol s ON s.withdraw_id=w.id LEFT JOIN merchant_withdraw_payout p ON p.withdraw_id=w.id
                WHERE w.id=?
                """
                                + (lock ? " FOR UPDATE" : ""),
                        id);
        return rows.isEmpty() ? null : rows.getFirst();
    }

    private static String stage(Map<String, Object> row) {
        if ("PENDING".equals(row.get("status"))) return "REVIEW";
        if (Set.of("READY", "UNKNOWN").contains(Objects.toString(row.get("payout_status"), "")))
            return (String) row.get("payout_status");
        return null;
    }

    private static LocalDateTime local(Object value) {
        require(value != null, "原阶段起点缺失，不能重造时限");
        return value instanceof LocalDateTime time
                ? time
                : ((java.sql.Timestamp) value).toLocalDateTime();
    }

    private static long number(Map<String, Object> row, String key) {
        return ((Number) row.get(key)).longValue();
    }

    private static void require(boolean value, String message) {
        if (!value) throw new BusinessException(409, message);
    }
}
