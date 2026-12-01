package com.foodorder.order.service.impl;

import com.foodorder.common.exception.BusinessException;
import com.foodorder.common.result.OutcomeStatus;
import com.foodorder.common.web.PageSupport;
import com.foodorder.order.client.MerchantInternalClient;
import com.foodorder.order.config.FulfillmentExceptionProperties;
import com.foodorder.order.dto.FulfillmentExceptionQuery;
import com.foodorder.order.vo.FulfillmentExceptionQueueVO;
import org.springframework.jdbc.core.DataClassRowMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 以案件/提示身份汇总，追加跟进记录不参与连接，列表与统计使用同一读取视图。 */
@Service
public class FulfillmentExceptionQueryService {
    private static final String FROM =
            """
            FROM (
              SELECT 'DELAY' AS target_type,d.id AS target_id,d.order_id,o.order_no,o.merchant_id,
                CONCAT(d.phase,'_DELAY') AS issue_type,d.handling_status,d.row_version,d.claimed_by,
                COALESCE(d.claimed_by,d.responsible_id) AS responsible_id,d.original_due_at_utc,d.next_followup_at_utc,d.last_note AS note
              FROM order_fulfillment_delay d JOIN orders o ON o.id=d.order_id
              UNION ALL
              SELECT 'ISSUE',h.issue_id,h.order_id,o.order_no,o.merchant_id,h.issue_type,h.handling_status,h.row_version,h.claimed_by,
                COALESCE(h.claimed_by,p.platform_owner_id),NULL,h.next_followup_at_utc,i.reason
              FROM order_fulfillment_issue_handling h JOIN order_fulfillment_issue i ON i.id=h.issue_id AND i.order_id=h.order_id
              JOIN orders o ON o.id=h.order_id JOIN order_fulfillment_delay_policy p ON p.order_id=h.order_id
            ) q
            """;
    private final JdbcTemplate jdbc;
    private final MerchantInternalClient merchants;
    private final FulfillmentExceptionService exceptions;
    private final FulfillmentExceptionProperties properties;
    private final TransactionTemplate reads;
    private final PickupCaseService pickups;

    public FulfillmentExceptionQueryService(
            JdbcTemplate jdbc,
            MerchantInternalClient merchants,
            FulfillmentExceptionService exceptions,
            FulfillmentExceptionProperties properties,
            PlatformTransactionManager manager) {
        this(jdbc, merchants, exceptions, properties, manager, null);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public FulfillmentExceptionQueryService(
            JdbcTemplate jdbc,
            MerchantInternalClient merchants,
            FulfillmentExceptionService exceptions,
            FulfillmentExceptionProperties properties,
            PlatformTransactionManager manager,
            PickupCaseService pickups) {
        this.jdbc = jdbc;
        this.merchants = merchants;
        this.exceptions = exceptions;
        this.properties = properties;
        reads = new TransactionTemplate(manager);
        reads.setReadOnly(true);
        reads.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
        this.pickups = pickups;
    }

    public FulfillmentExceptionQueueVO query(
            String role, Long actorId, FulfillmentExceptionQuery input) {
        if (actorId == null || actorId <= 0 || !Set.of("MERCHANT", "ADMIN").contains(role))
            throw new BusinessException(403, "无权查询履约异常");
        if (!exceptions.ready() || !properties.workbenchEnabled())
            throw new BusinessException(503, "履约异常队列尚未开放");
        var safe =
                input == null
                        ? new FulfillmentExceptionQuery(
                                null, null, null, null, null, null, null, null, null)
                        : input;
        if (safe.targetType() != null
                        && !Set.of("DELAY", "ISSUE", "PICKUP_CASE").contains(safe.targetType())
                || safe.issueType() != null
                        && !Set.of(
                                        "PREPARATION_DELAY",
                                        "DELIVERY_DELAY",
                                        "UNABLE_TO_DELIVER",
                                        "NOT_RECEIVED",
                                        "PICKUP_UNCLAIMED",
                                        "OTHER")
                                .contains(safe.issueType())
                || safe.handlingStatus() != null
                        && !Set.of(
                                        "MERCHANT",
                                        "FOLLOWING",
                                        "PLATFORM",
                                        "DONE",
                                        "RESOLVED",
                                        "WAITING",
                                        "CONTACT_DUE",
                                        "MANUAL_REQUIRED",
                                        "CLOSED")
                                .contains(safe.handlingStatus())
                || safe.merchantId() != null && safe.merchantId() <= 0
                || safe.claimedBy() != null && safe.claimedBy() <= 0)
            throw new BusinessException(400, "履约异常筛选参数无效");
        List<Long> merchantIds = null;
        if ("MERCHANT".equals(role)) {
            if (safe.claimedBy() != null) throw new BusinessException(403, "商家不能按平台处理人查询");
            var permission = merchants.listActiveMerchantIds(actorId);
            if (permission == null
                    || permission.getCode() != 200
                    || permission.getData() == null
                    || permission.getOutcome() != null
                            && permission.getOutcome() != OutcomeStatus.SUCCESS)
                throw BusinessException.fromResult(permission, "无法核实商家权限");
            merchantIds = permission.getData();
            if (safe.merchantId() != null && !merchantIds.contains(safe.merchantId()))
                throw new BusinessException(403, "无权查询该门店");
        }
        var allowed = merchantIds;
        String from =
                pickups != null && pickups.ready()
                        ? FROM.replace(
                                ") q",
                                """
              UNION ALL
              SELECT 'PICKUP_CASE',c.order_id,c.order_id,o.order_no,o.merchant_id,'PICKUP_UNCLAIMED',c.stage,c.row_version,c.claimed_by,
                COALESCE(c.claimed_by,p.platform_owner_id),c.original_deadline_utc,
                CASE WHEN c.stage='CLOSED' THEN NULL WHEN c.stage='MANUAL_REQUIRED' THEN c.manual_at_utc ELSE COALESCE(c.next_reminder_at_utc,c.effective_deadline_utc) END,c.manual_reason
              FROM order_pickup_case c JOIN orders o ON o.id=c.order_id JOIN order_pickup_policy p ON p.order_id=c.order_id
            ) q
            """)
                        : FROM;
        return reads.execute(
                tx -> {
                    var args = new ArrayList<Object>();
                    var where = new StringBuilder(" WHERE 1=1");
                    if (allowed != null) {
                        if (allowed.isEmpty()) where.append(" AND 1=0");
                        else {
                            where.append(" AND q.merchant_id IN (")
                                    .append(
                                            String.join(
                                                    ",", Collections.nCopies(allowed.size(), "?")))
                                    .append(")");
                            args.addAll(allowed);
                        }
                    }
                    if (safe.merchantId() != null) {
                        where.append(" AND q.merchant_id=?");
                        args.add(safe.merchantId());
                    }
                    if (safe.targetType() != null) {
                        where.append(" AND q.target_type=?");
                        args.add(safe.targetType());
                    }
                    if (safe.issueType() != null) {
                        where.append(" AND q.issue_type=?");
                        args.add(safe.issueType());
                    }
                    if (safe.handlingStatus() != null) {
                        where.append(" AND q.handling_status=?");
                        args.add(safe.handlingStatus());
                    }
                    if (safe.claimedBy() != null) {
                        where.append(" AND q.claimed_by=?");
                        args.add(safe.claimedBy());
                    }
                    if (!Boolean.TRUE.equals(safe.includeClosed()))
                        where.append(" AND q.handling_status NOT IN ('DONE','RESOLVED','CLOSED')");
                    if (Boolean.TRUE.equals(safe.overdue())) {
                        where.append(
                                " AND q.next_followup_at_utc<=? AND q.handling_status NOT IN ('DONE','RESOLVED','CLOSED')");
                        args.add(exceptions.now());
                    }
                    long total =
                            jdbc.queryForObject(
                                    "SELECT COUNT(*) " + from + where, Long.class, args.toArray());
                    Map<String, Long> counts = new LinkedHashMap<>();
                    jdbc.query(
                            "SELECT CONCAT(q.target_type,':',q.issue_type) AS kind,COUNT(*) AS total "
                                    + from
                                    + where
                                    + " GROUP BY q.target_type,q.issue_type",
                            rs -> {
                                counts.put(rs.getString("kind"), rs.getLong("total"));
                            },
                            args.toArray());
                    long current = PageSupport.current(safe.current()),
                            size = PageSupport.size(safe.size()),
                            offset;
                    try {
                        offset = Math.multiplyExact(current - 1, size);
                    } catch (ArithmeticException invalid) {
                        throw new BusinessException(400, "分页超出范围");
                    }
                    args.add(size);
                    args.add(offset);
                    var rows =
                            jdbc.query(
                                    "SELECT q.* "
                                            + from
                                            + where
                                            + " ORDER BY (q.next_followup_at_utc IS NULL),q.next_followup_at_utc,q.order_id,q.target_type,q.target_id LIMIT ? OFFSET ?",
                                    new DataClassRowMapper<>(QueueRow.class),
                                    args.toArray());
                    return new FulfillmentExceptionQueueVO(
                            current,
                            size,
                            total,
                            Map.copyOf(counts),
                            exceptions.now().atOffset(ZoneOffset.UTC),
                            rows.stream()
                                    .map(FulfillmentExceptionVoMapper.INSTANCE::item)
                                    .toList());
                });
    }

    record QueueRow(
            String targetType,
            Long targetId,
            Long orderId,
            String orderNo,
            Long merchantId,
            String issueType,
            String handlingStatus,
            Long rowVersion,
            Long claimedBy,
            Long responsibleId,
            LocalDateTime originalDueAtUtc,
            LocalDateTime nextFollowupAtUtc,
            String note) {}
}
