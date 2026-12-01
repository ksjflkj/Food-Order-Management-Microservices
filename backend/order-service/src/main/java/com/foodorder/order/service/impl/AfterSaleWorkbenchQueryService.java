package com.foodorder.order.service.impl;

import com.foodorder.common.exception.BusinessException;
import com.foodorder.common.result.OutcomeStatus;
import com.foodorder.common.web.PageSupport;
import com.foodorder.order.client.MerchantInternalClient;
import com.foodorder.order.dto.AfterSaleWorkbenchQuery;
import com.foodorder.order.vo.AfterSaleWorkbenchVO;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** 单售后计数；同一次列表、统计在 repeatable-read 视图内读取，效果使用 EXISTS。 */
@Service
public class AfterSaleWorkbenchQueryService {
    private static final String PHASE =
            """
            CASE WHEN s.status='REQUESTED' THEN 'MERCHANT' WHEN s.status='ARBITRATING' THEN 'PLATFORM'
                WHEN s.status IN ('REFUND_PENDING','REFUND_PROCESSING') THEN 'EXECUTION'
                WHEN s.status IN ('REFUNDED','RESOURCE_COMPLETED') AND s.resource_completed=0 AND EXISTS
                    (SELECT 1 FROM order_after_sale_effect e WHERE e.after_sale_id=s.id AND e.effect_kind<>'NOTIFY' AND e.status<>'SUCCESS') THEN 'RECOVERY'
                ELSE 'CLOSED' END
            """;
    private static final String OVERDUE =
            "((s.status='REQUESTED' AND h.merchant_reply_due_at<=?) OR (s.status='ARBITRATING' AND h.platform_remind_at<=?))";
    private final JdbcTemplate jdbc;
    private final MerchantInternalClient merchants;
    private final AfterSaleHandlingCoordinator handling;
    private final Clock clock;
    private final TransactionTemplate reads;

    public AfterSaleWorkbenchQueryService(
            JdbcTemplate jdbc,
            MerchantInternalClient merchants,
            AfterSaleHandlingCoordinator handling,
            Clock clock,
            PlatformTransactionManager manager) {
        this.jdbc = jdbc;
        this.merchants = merchants;
        this.handling = handling;
        this.clock = clock;
        reads = new TransactionTemplate(manager);
        reads.setReadOnly(true);
        reads.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
    }

    public AfterSaleWorkbenchVO query(
            String actorType, Long actorId, AfterSaleWorkbenchQuery query) {
        require(actorId != null && actorId > 0, "未登录");
        require(Set.of("ADMIN", "MERCHANT").contains(actorType), "无权查询售后工作台");
        if (!handling.workbenchEnabled()) throw new BusinessException(503, "售后工作台尚未开放");
        var safe =
                query == null
                        ? new AfterSaleWorkbenchQuery(null, null, null, null, null, 1L, 10L)
                        : query;
        String phase = safe.phase() == null ? "ALL" : safe.phase(),
                claim = safe.claim() == null ? "ALL" : safe.claim();
        if (!Set.of("ALL", "MERCHANT", "PLATFORM", "EXECUTION", "RECOVERY", "CLOSED")
                        .contains(phase)
                || !Set.of("ALL", "UNCLAIMED", "MINE").contains(claim)
                || safe.merchantId() != null && safe.merchantId() <= 0
                || safe.claimedBy() != null && safe.claimedBy() <= 0)
            throw new BusinessException(400, "售后筛选参数不合法");
        List<Long> ids = null;
        if ("MERCHANT".equals(actorType)) {
            require("ALL".equals(claim) && safe.claimedBy() == null, "商家不可按平台处理人查询");
            var permission = merchants.listActiveMerchantIds(actorId);
            if (permission == null
                    || permission.getCode() != 200
                    || permission.getOutcome() != null
                            && permission.getOutcome() != OutcomeStatus.SUCCESS
                    || permission.getData() == null)
                throw BusinessException.fromResult(permission, "商家权限确认失败");
            ids = permission.getData();
            require(safe.merchantId() == null || ids.contains(safe.merchantId()), "无权查询该门店");
        }
        List<Long> authorizedIds = ids;
        return reads.execute(
                tx -> {
                    LocalDateTime now = handling.now();
                    List<Object> parameters = new ArrayList<>();
                    StringBuilder where = new StringBuilder(" WHERE 1=1");
                    if (authorizedIds != null) {
                        if (authorizedIds.isEmpty()) where.append(" AND 1=0");
                        else {
                            where.append(" AND s.merchant_id IN (")
                                    .append(
                                            String.join(
                                                    ",",
                                                    Collections.nCopies(authorizedIds.size(), "?")))
                                    .append(")");
                            parameters.addAll(authorizedIds);
                        }
                    }
                    if (safe.merchantId() != null) {
                        where.append(" AND s.merchant_id=?");
                        parameters.add(safe.merchantId());
                    }
                    if ("UNCLAIMED".equals(claim))
                        where.append(" AND s.status='ARBITRATING' AND h.claimed_by IS NULL");
                    if ("MINE".equals(claim)) {
                        where.append(" AND s.status='ARBITRATING' AND h.claimed_by=?");
                        parameters.add(actorId);
                    }
                    if (safe.claimedBy() != null) {
                        where.append(" AND h.claimed_by=?");
                        parameters.add(safe.claimedBy());
                    }
                    if (Boolean.TRUE.equals(safe.overdue())) {
                        where.append(" AND ").append(OVERDUE);
                        parameters.add(now);
                        parameters.add(now);
                    }
                    String from =
                            " FROM order_after_sale s JOIN orders o ON o.id=s.order_id LEFT JOIN order_after_sale_handling h ON h.after_sale_id=s.id";
                    Map<String, Long> counts = new LinkedHashMap<>();
                    for (String key :
                            List.of("MERCHANT", "PLATFORM", "EXECUTION", "RECOVERY", "CLOSED"))
                        counts.put(key, 0L);
                    jdbc.query(
                            "SELECT "
                                    + PHASE
                                    + " AS phase,COUNT(*) AS total"
                                    + from
                                    + where
                                    + " GROUP BY phase",
                            rs -> {
                                counts.put(rs.getString("phase"), rs.getLong("total"));
                            },
                            parameters.toArray());
                    if (!"ALL".equals(phase)) {
                        where.append(" AND (").append(PHASE).append(")=?");
                        parameters.add(phase);
                    }
                    long total =
                            jdbc.queryForObject(
                                    "SELECT COUNT(*)" + from + where,
                                    Long.class,
                                    parameters.toArray());
                    long current = PageSupport.current(safe.current()),
                            size = PageSupport.size(safe.size());
                    long offset;
                    try {
                        offset = Math.multiplyExact(current - 1, size);
                    } catch (ArithmeticException invalid) {
                        throw new BusinessException(400, "分页超出范围");
                    }
                    parameters.add(size);
                    parameters.add(offset);
                    var records =
                            jdbc.query(
                                    "SELECT s.id,s.order_id,o.order_no,s.merchant_id,o.merchant_name,s.after_sale_no,s.status,s.user_refund,s.create_time,"
                                            + PHASE
                                            + " AS phase"
                                            + from
                                            + where
                                            + " ORDER BY s.create_time DESC,s.id DESC LIMIT ? OFFSET ?",
                                    (rs, n) -> {
                                        long id = rs.getLong("id");
                                        var row = handling.find(id, false);
                                        String status = rs.getString("status");
                                        require(
                                                row == null
                                                        || Objects.equals(
                                                                row.orderId(),
                                                                rs.getLong("order_id")),
                                                "售后处理归属异常，请联系平台核查");
                                        var accepted =
                                                row == null
                                                        ? LocalDateTime.ofInstant(
                                                                rs.getTimestamp("create_time")
                                                                        .toLocalDateTime()
                                                                        .atZone(clock.getZone())
                                                                        .toInstant(),
                                                                ZoneOffset.UTC)
                                                        : row.acceptedAt();
                                        boolean overdue =
                                                row != null
                                                        && ("REQUESTED".equals(status)
                                                                        && !now.isBefore(
                                                                                row
                                                                                        .merchantReplyDueAt())
                                                                || "ARBITRATING".equals(status)
                                                                        && row.platformRemindAt()
                                                                                != null
                                                                        && !now.isBefore(
                                                                                row
                                                                                        .platformRemindAt()));
                                        var pending =
                                                jdbc.queryForList(
                                                        "SELECT effect_kind FROM order_after_sale_effect WHERE after_sale_id=? AND effect_kind<>'NOTIFY' AND status<>'SUCCESS' ORDER BY id LIMIT 100",
                                                        String.class,
                                                        id);
                                        boolean issue =
                                                jdbc.queryForObject(
                                                        "SELECT EXISTS(SELECT 1 FROM order_after_sale_handling_notice WHERE after_sale_id=? AND status<>'SUCCEEDED' AND retry_count>0)",
                                                        Boolean.class,
                                                        id);
                                        return new AfterSaleWorkbenchVO.Item(
                                                id,
                                                rs.getLong("order_id"),
                                                rs.getString("order_no"),
                                                rs.getLong("merchant_id"),
                                                rs.getString("merchant_name"),
                                                rs.getString("after_sale_no"),
                                                status,
                                                rs.getString("phase"),
                                                rs.getBigDecimal("user_refund"),
                                                accepted.atOffset(ZoneOffset.UTC),
                                                handling.view(row),
                                                overdue,
                                                issue,
                                                pending);
                                    },
                                    parameters.toArray());
                    return new AfterSaleWorkbenchVO(
                            current,
                            size,
                            total,
                            Map.copyOf(counts),
                            now.atOffset(ZoneOffset.UTC),
                            "order_after_sale",
                            records);
                });
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new BusinessException(403, message);
    }
}
