package com.foodorder.merchant.service.impl;

import com.foodorder.common.exception.BusinessException;
import com.foodorder.common.web.PageSupport;
import com.foodorder.merchant.config.MerchantPayoutCapabilities;
import com.foodorder.merchant.config.MerchantWithdrawReconciliationCapabilities;
import com.foodorder.merchant.dto.MerchantWithdrawQueryDTO;
import com.foodorder.merchant.entity.MerchantWithdraw;
import com.foodorder.merchant.vo.MerchantWithdrawVO;
import com.foodorder.merchant.vo.MerchantWithdrawalOverviewVO;
import com.foodorder.merchant.vo.MerchantWithdrawalPage;
import org.springframework.jdbc.core.BeanPropertyRowMapper;
import org.springframework.jdbc.core.ColumnMapRowMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** 单提现聚合；证据及异常使用 EXISTS，避免一单多依据放大统计及分页。 */
@Service
public class MerchantWithdrawalQueryService {
    private final JdbcTemplate jdbc;
    private final boolean ready, history;
    private final TransactionTemplate read;
    private final Map<String, String> queues = new LinkedHashMap<>();
    private final Map<String, String> rowQueues = new LinkedHashMap<>();
    private final String from, joins;

    public MerchantWithdrawalQueryService(
            JdbcTemplate source,
            MerchantPayoutCapabilities payout,
            MerchantWithdrawReconciliationCapabilities reconciliation,
            PlatformTransactionManager manager) {
        jdbc = new JdbcTemplate(Objects.requireNonNull(source.getDataSource()));
        jdbc.setQueryTimeout(2);
        ready = payout.ready();
        history = reconciliation.ready();
        read = new TransactionTemplate(manager);
        read.setReadOnly(true);
        read.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
        joins =
                " LEFT JOIN merchant_withdraw_protocol s ON s.withdraw_id=w.id LEFT JOIN merchant_withdraw_payout p ON p.withdraw_id=w.id"
                        + (history
                                ? " LEFT JOIN merchant_withdraw_reconciliation r ON r.withdraw_id=w.id"
                                : "");
        from = " FROM merchant_withdraw w" + joins;
        queues.put("PENDING_REVIEW", "w.status='PENDING'");
        for (String state :
                List.of("READY", "PROCESSING", "UNKNOWN", "SUCCEEDED", "FAILED", "CANCELLED"))
            queues.put(state, "p.status='" + state + "'");
        queues.put(
                "PENDING_EVIDENCE",
                "(EXISTS(SELECT 1 FROM merchant_withdraw_evidence e WHERE e.withdraw_id=w.id AND e.verdict='PENDING')"
                        + (history
                                ? " OR EXISTS(SELECT 1 FROM merchant_withdraw_reconciliation_evidence re WHERE re.withdraw_id=w.id AND re.verdict='PENDING')"
                                : "")
                        + ")");
        queues.put(
                "OPEN_EXCEPTION",
                "EXISTS(SELECT 1 FROM merchant_withdraw_exception x WHERE x.withdraw_id=w.id AND x.status='OPEN')");
        queues.put("HISTORY", "s.withdraw_id IS NULL AND w.status='APPROVED'");
        queues.put(
                "HISTORY_UNVERIFIED",
                queues.get("HISTORY")
                        + (history ? " AND COALESCE(r.conclusion,'UNVERIFIED')<>'PAID'" : ""));
        queues.put(
                "HISTORY_PAID",
                history ? queues.get("HISTORY") + " AND r.conclusion='PAID'" : "false");
        queues.put(
                "HISTORY_NOT_PAID",
                history ? queues.get("HISTORY") + " AND r.conclusion='NOT_PAID'" : "false");
        queues.put(
                "HISTORY_DISCREPANCY",
                history ? queues.get("HISTORY") + " AND r.conclusion='DISCREPANCY'" : "false");
        rowQueues.putAll(queues);
        for (String state :
                List.of("READY", "PROCESSING", "UNKNOWN", "SUCCEEDED", "FAILED", "CANCELLED"))
            rowQueues.put(
                    state,
                    "EXISTS(SELECT 1 FROM merchant_withdraw_payout rp WHERE rp.withdraw_id=w.id AND rp.status='"
                            + state
                            + "')");
        String old =
                "NOT EXISTS(SELECT 1 FROM merchant_withdraw_protocol rs WHERE rs.withdraw_id=w.id) AND w.status='APPROVED'";
        rowQueues.put("HISTORY", old);
        rowQueues.put(
                "HISTORY_UNVERIFIED",
                old
                        + (history
                                ? " AND NOT EXISTS(SELECT 1 FROM merchant_withdraw_reconciliation rr WHERE rr.withdraw_id=w.id AND rr.conclusion='PAID')"
                                : ""));
        for (var pair :
                Map.of(
                                "HISTORY_PAID",
                                "PAID",
                                "HISTORY_NOT_PAID",
                                "NOT_PAID",
                                "HISTORY_DISCREPANCY",
                                "DISCREPANCY")
                        .entrySet())
            rowQueues.put(
                    pair.getKey(),
                    history
                            ? old
                                    + " AND EXISTS(SELECT 1 FROM merchant_withdraw_reconciliation rr WHERE rr.withdraw_id=w.id AND rr.conclusion='"
                                    + pair.getValue()
                                    + "')"
                            : "false");
    }

    public boolean ready() {
        return ready;
    }

    public MerchantWithdrawalPage page(MerchantWithdrawQueryDTO query) {
        require(ready, "新版提现查询能力未安装");
        long page = PageSupport.current(query.getCurrent()),
                size = PageSupport.size(query.getSize());
        require(page <= 100000, "页码过大");
        List<Object> args = new ArrayList<>();
        String filter = " WHERE true";
        if (query.getMerchantId() != null) {
            require(query.getMerchantId() > 0, "门店标识无效");
            filter += " AND w.merchant_id=?";
            args.add(query.getMerchantId());
        }
        if (query.getStatus() != null && !query.getStatus().isBlank()) {
            require(
                    Set.of("PENDING", "APPROVED", "REJECTED").contains(query.getStatus()),
                    "审核状态无效");
            filter += " AND w.status=?";
            args.add(query.getStatus());
        }
        String rowFilter = filter;
        if (query.getQueue() != null
                && !query.getQueue().isBlank()
                && !query.getQueue().equals("ALL")) {
            require(queues.containsKey(query.getQueue()), "提现队列无效");
            filter += " AND (" + queues.get(query.getQueue()) + ")";
            rowFilter += " AND (" + rowQueues.get(query.getQueue()) + ")";
        }
        String where = filter;
        String limited =
                " FROM (SELECT w.* FROM merchant_withdraw w"
                        + rowFilter
                        + " ORDER BY w.create_time DESC,w.id DESC LIMIT ? OFFSET ?) w"
                        + joins;
        return read.execute(
                t -> {
                    long total =
                            jdbc.queryForObject(
                                    "SELECT COUNT(*)" + from + where, Long.class, args.toArray());
                    var values = new ArrayList<>(args);
                    values.add(size);
                    values.add((page - 1) * size);
                    String fields =
                            "w.*,s.withdraw_id,s.row_version,s.hold_cents,s.review_actor_id,s.review_time,s.review_reason,p.payout_no,p.status AS payout_status,"
                                    + "p.started_time,p.unknown_since,p.confirmed_time,p.paid_time,p.hold_outcome,p.offset_cents,p.reserved_cents,"
                                    + (history
                                            ? "COALESCE(r.conclusion,'UNVERIFIED') AS history_payment_status,COALESCE(r.reclassified,false) AS history_reclassified"
                                            : "NULL AS history_payment_status,false AS history_reclassified");
                    var rowMapper =
                            new BeanPropertyRowMapper<MerchantWithdraw>(MerchantWithdraw.class);
                    var metadataMapper = new ColumnMapRowMapper();
                    var rows =
                            jdbc.query(
                                    "SELECT "
                                            + fields
                                            + limited
                                            + " ORDER BY w.create_time DESC,w.id DESC",
                                    (rs, n) -> {
                                        var row = rowMapper.mapRow(rs, n);
                                        var v = new MerchantWithdrawVO();
                                        v.setId(row.getId());
                                        v.setMerchantId(row.getMerchantId());
                                        v.setRequestNo(row.getRequestNo());
                                        v.setAmount(row.getAmount());
                                        v.setStatus(row.getStatus());
                                        v.setRejectReason(row.getRejectReason());
                                        v.setAccountName(row.getAccountName());
                                        v.setAccountNo(row.getAccountNo());
                                        v.setBankName(row.getBankName());
                                        v.setCreateTime(row.getCreateTime());
                                        v.setUpdateTime(row.getUpdateTime());
                                        MerchantWithdrawalCoordinator.enrichJoined(
                                                v, metadataMapper.mapRow(rs, n));
                                        return v;
                                    },
                                    values.toArray());
                    var result = new MerchantWithdrawalPage(page, size, total, now());
                    result.setRecords(rows);
                    return result;
                });
    }

    public MerchantWithdrawalOverviewVO overview(Long merchantId) {
        require(ready, "新版提现统计能力未安装");
        require(merchantId == null || merchantId > 0, "门店标识无效");
        return overviewScoped(merchantId == null ? null : List.of(merchantId));
    }

    /** 调用方必须先核验本人门店；每次最多100个已授权门店，禁止空名单扩大为平台查询。 */
    public MerchantWithdrawalOverviewVO overviewForMerchants(List<Long> merchantIds) {
        require(ready, "新版提现统计能力未安装");
        require(
                merchantIds != null
                        && !merchantIds.isEmpty()
                        && merchantIds.size() <= 100
                        && merchantIds.stream().allMatch(id -> id != null && id > 0),
                "本人门店查询范围无效");
        return overviewScoped(merchantIds.stream().distinct().toList());
    }

    private MerchantWithdrawalOverviewVO overviewScoped(List<Long> merchantIds) {
        return read.execute(
                t -> {
                    var sql = new StringBuilder("SELECT ");
                    int i = 0;
                    for (var q : queues.values()) {
                        sql.append("COUNT(CASE WHEN ")
                                .append(q)
                                .append(" THEN 1 END) AS c")
                                .append(i)
                                .append(",COALESCE(SUM(CASE WHEN ")
                                .append(q)
                                .append(" THEN w.amount ELSE 0 END),0) AS a")
                                .append(i)
                                .append(',');
                        i++;
                    }
                    sql.append(
                                    "COALESCE(SUM(CASE WHEN s.withdraw_id IS NOT NULL THEN s.hold_cents/100.0 WHEN w.status='PENDING' THEN w.amount ELSE 0 END),0) AS held")
                            .append(from);
                    if (merchantIds != null)
                        sql.append(" WHERE w.merchant_id IN (")
                                .append(
                                        String.join(
                                                ",", Collections.nCopies(merchantIds.size(), "?")))
                                .append(')');
                    var values =
                            jdbc.queryForMap(
                                    sql.toString(),
                                    merchantIds == null ? new Object[] {} : merchantIds.toArray());
                    var result = new LinkedHashMap<String, MerchantWithdrawalOverviewVO.Bucket>();
                    i = 0;
                    for (String key : queues.keySet()) {
                        result.put(
                                key,
                                new MerchantWithdrawalOverviewVO.Bucket(
                                        ((Number) values.get("c" + i)).longValue(),
                                        new BigDecimal(values.get("a" + i).toString())));
                        i++;
                    }
                    return new MerchantWithdrawalOverviewVO(
                            Collections.unmodifiableMap(result),
                            new BigDecimal(values.get("held").toString()).setScale(2),
                            now());
                });
    }

    private OffsetDateTime now() {
        return jdbc.queryForObject("SELECT UTC_TIMESTAMP(6)", LocalDateTime.class)
                .atOffset(ZoneOffset.UTC);
    }

    private static void require(boolean value, String message) {
        if (!value) throw new BusinessException(400, message);
    }
}
