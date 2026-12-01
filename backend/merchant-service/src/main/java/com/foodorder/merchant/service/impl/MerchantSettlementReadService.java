package com.foodorder.merchant.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.foodorder.common.exception.BusinessException;
import com.foodorder.common.web.PageSupport;
import com.foodorder.merchant.config.MerchantWithdrawalOperationsCapabilities;
import com.foodorder.merchant.entity.MerchantSettlementItem;
import com.foodorder.merchant.entity.MerchantStatement;
import com.foodorder.merchant.mapper.MerchantMapper;
import com.foodorder.merchant.mapper.MerchantSettlementItemMapper;
import com.foodorder.merchant.mapper.MerchantStatementMapper;
import com.foodorder.merchant.vo.SettlementItemVO;
import com.foodorder.merchant.vo.SettlementStatementLineVO;
import com.foodorder.merchant.vo.SettlementStatementVO;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDate;
import java.util.Objects;

@Service
public class MerchantSettlementReadService {
    public record ItemTotals(
            long orders,
            long grossCents,
            long commissionCents,
            long adjustedNetCents,
            long pendingCents,
            long netCents) {}

    public record Items(Page<SettlementItemVO> page, ItemTotals totals) {}

    public record LineTotals(
            long count,
            long pending,
            long available,
            long afterSale,
            long withdrawHold,
            long debt,
            long withdrawn,
            long earned) {}

    public record StatementDetail(
            SettlementStatementVO statement,
            Page<SettlementStatementLineVO> page,
            LineTotals totals) {}

    private final MerchantMapper merchants;
    private final MerchantSettlementItemMapper items;
    private final MerchantStatementMapper statements;
    private final MerchantFundLedgerService funds;
    private final JdbcTemplate jdbc;
    private final TransactionTemplate read;
    private final MerchantWithdrawalOperationsCapabilities withdrawalOperations;

    /** 保留原构造器给既有测试和直接调用方：不关联提现运营能力。 */
    public MerchantSettlementReadService(
            MerchantMapper merchants,
            MerchantSettlementItemMapper items,
            MerchantStatementMapper statements,
            MerchantFundLedgerService funds,
            JdbcTemplate jdbc,
            PlatformTransactionManager manager) {
        this(merchants, items, statements, funds, jdbc, manager, null);
    }

    @Autowired
    public MerchantSettlementReadService(
            MerchantMapper merchants,
            MerchantSettlementItemMapper items,
            MerchantStatementMapper statements,
            MerchantFundLedgerService funds,
            JdbcTemplate jdbc,
            PlatformTransactionManager manager,
            MerchantWithdrawalOperationsCapabilities withdrawalOperations) {
        this.merchants = merchants;
        this.items = items;
        this.statements = statements;
        this.funds = funds;
        this.jdbc = jdbc;
        read = new TransactionTemplate(manager);
        read.setReadOnly(true);
        read.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
        this.withdrawalOperations = withdrawalOperations;
    }

    public void authorize(String role, Long actor, Long merchantId) {
        require(actor != null && actor > 0, 401, "用户未登录");
        require(merchantId != null && merchantId > 0, 400, "门店标识无效");
        if (!"ADMIN".equals(role)) {
            require("MERCHANT".equals(role), 403, "无权查询结算");
            var merchant = merchants.selectById(merchantId);
            require(
                    merchant != null && Objects.equals(actor, merchant.getUserId()),
                    403,
                    "无权查询该门店");
        }
        require(funds.ready(), 503, "账期结算能力未安装");
    }

    public Items items(
            String role, Long actor, Long merchantId, String state, Long current, Long size) {
        authorize(role, actor, merchantId);
        Boolean released = state(state);
        return read.execute(
                tx -> {
                    var query =
                            new LambdaQueryWrapper<MerchantSettlementItem>()
                                    .eq(MerchantSettlementItem::getMerchantId, merchantId)
                                    .eq(
                                            released != null,
                                            MerchantSettlementItem::getReleased,
                                            released)
                                    .orderByDesc(MerchantSettlementItem::getOrderId);
                    var rows =
                            items.selectPage(
                                    new Page<>(
                                            PageSupport.current(current), PageSupport.size(size)),
                                    query);
                    var page =
                            new Page<SettlementItemVO>(
                                    rows.getCurrent(), rows.getSize(), rows.getTotal());
                    page.setRecords(
                            rows.getRecords().stream()
                                    .map(SettlementVoMapper.INSTANCE::item)
                                    .toList());
                    String filter =
                            released == null ? "" : " AND released=" + (released ? "1" : "0");
                    var totals =
                            jdbc.queryForObject(
                                    """
                    SELECT COUNT(*),COALESCE(SUM(gross_cents),0),COALESCE(SUM(commission_cents),0),COALESCE(SUM(net_adjusted_cents),0),
                        COALESCE(SUM(pending_cents),0),COALESCE(SUM(gross_cents-commission_cents-net_adjusted_cents),0)
                    FROM merchant_settlement_item WHERE merchant_id=?
                    """
                                            + filter,
                                    (rs, n) ->
                                            new ItemTotals(
                                                    rs.getLong(1),
                                                    rs.getLong(2),
                                                    rs.getLong(3),
                                                    rs.getLong(4),
                                                    rs.getLong(5),
                                                    rs.getLong(6)),
                                    merchantId);
                    return new Items(page, totals);
                });
    }

    public Page<SettlementStatementVO> statements(
            String role,
            Long actor,
            Long merchantId,
            LocalDate from,
            LocalDate to,
            Long current,
            Long size) {
        authorize(role, actor, merchantId);
        require(from == null || to == null || !from.isAfter(to), 400, "账期范围无效");
        var rows =
                statements.selectPage(
                        new Page<>(PageSupport.current(current), PageSupport.size(size)),
                        new LambdaQueryWrapper<MerchantStatement>()
                                .eq(MerchantStatement::getMerchantId, merchantId)
                                .ge(from != null, MerchantStatement::getPeriodDate, from)
                                .le(to != null, MerchantStatement::getPeriodDate, to)
                                .orderByDesc(MerchantStatement::getPeriodDate));
        var page =
                new Page<SettlementStatementVO>(rows.getCurrent(), rows.getSize(), rows.getTotal());
        page.setRecords(
                rows.getRecords().stream().map(SettlementVoMapper.INSTANCE::statement).toList());
        return page;
    }

    public StatementDetail detail(
            String role, Long actor, Long merchantId, Long id, Long current, Long size) {
        authorize(role, actor, merchantId);
        return read.execute(
                tx -> {
                    var row = statements.selectById(id);
                    require(
                            row != null && Objects.equals(row.getMerchantId(), merchantId),
                            403,
                            "账单不属于该门店");
                    LineTotals totals =
                            jdbc.queryForObject(
                                    """
                    SELECT COUNT(*),COALESCE(SUM(l.pending_delta),0),COALESCE(SUM(l.available_delta),0),COALESCE(SUM(l.after_sale_delta),0),
                        COALESCE(SUM(l.withdraw_hold_delta),0),COALESCE(SUM(l.debt_delta),0),COALESCE(SUM(l.withdrawn_delta),0),COALESCE(SUM(l.earned_delta),0)
                    FROM merchant_statement_line sl JOIN merchant_fund_ledger l ON l.id=sl.ledger_id WHERE sl.statement_id=?
                    """,
                                    (rs, n) ->
                                            new LineTotals(
                                                    rs.getLong(1),
                                                    rs.getLong(2),
                                                    rs.getLong(3),
                                                    rs.getLong(4),
                                                    rs.getLong(5),
                                                    rs.getLong(6),
                                                    rs.getLong(7),
                                                    rs.getLong(8)),
                                    id);
                    long pageNo = PageSupport.current(current), pageSize = PageSupport.size(size);
                    require(pageNo <= 100000, 400, "页码过大");
                    boolean linked = withdrawalOperations != null && withdrawalOperations.ready();
                    String context =
                            linked
                                    ? "l.withdraw_id AS ctx_withdraw_id,l.payout_no AS ctx_payout_no,CASE WHEN l.event_type='WITHDRAW_SUCCESS' THEN p.paid_time END AS ctx_paid_time"
                                    : "NULL AS ctx_withdraw_id,NULL AS ctx_payout_no,NULL AS ctx_paid_time";
                    var records =
                            jdbc.query(
                                    "SELECT l.*,sl.origin_statement_id,"
                                            + context
                                            + " FROM merchant_statement_line sl JOIN merchant_fund_ledger l ON l.id=sl.ledger_id"
                                            + (linked
                                                    ? " LEFT JOIN merchant_withdraw_payout p ON p.payout_no=l.payout_no AND p.withdraw_id=l.withdraw_id AND p.merchant_id=l.merchant_id"
                                                    : "")
                                            + " WHERE sl.statement_id=? ORDER BY l.id LIMIT ? OFFSET ?",
                                    (rs, n) ->
                                            new SettlementStatementLineVO(
                                                    rs.getLong("id"),
                                                    (Long) rs.getObject("order_id"),
                                                    (Long) rs.getObject("origin_statement_id"),
                                                    rs.getString("event_type"),
                                                    rs.getLong("pending_delta"),
                                                    rs.getLong("available_delta"),
                                                    rs.getLong("after_sale_delta"),
                                                    rs.getLong("withdraw_hold_delta"),
                                                    rs.getLong("debt_delta"),
                                                    rs.getLong("withdrawn_delta"),
                                                    rs.getLong("earned_delta"),
                                                    rs.getTimestamp("create_time")
                                                            .toLocalDateTime(),
                                                    (Long) rs.getObject("ctx_withdraw_id"),
                                                    rs.getString("ctx_payout_no"),
                                                    rs.getTimestamp("ctx_paid_time") == null
                                                            ? null
                                                            : rs.getTimestamp("ctx_paid_time")
                                                                    .toLocalDateTime()
                                                                    .atOffset(
                                                                            java.time.ZoneOffset
                                                                                    .UTC),
                                                    rs.getTimestamp("create_time")
                                                            .toLocalDateTime()
                                                            .atOffset(java.time.ZoneOffset.UTC)),
                                    id,
                                    pageSize,
                                    (pageNo - 1) * pageSize);
                    var page =
                            new Page<SettlementStatementLineVO>(pageNo, pageSize, totals.count());
                    page.setRecords(records);
                    return new StatementDetail(
                            SettlementVoMapper.INSTANCE.statement(row), page, totals);
                });
    }

    private static Boolean state(String value) {
        if (value == null || "ALL".equals(value)) return null;
        if ("PENDING".equals(value)) return false;
        if ("RELEASED".equals(value)) return true;
        throw new BusinessException(400, "结算状态无效");
    }

    private static void require(boolean value, int code, String message) {
        if (!value) throw new BusinessException(code, message);
    }
}
