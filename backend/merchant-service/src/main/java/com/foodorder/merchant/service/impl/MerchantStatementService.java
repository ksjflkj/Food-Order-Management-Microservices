package com.foodorder.merchant.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.foodorder.common.exception.BusinessException;
import com.foodorder.merchant.entity.MerchantFundLedger;
import com.foodorder.merchant.entity.MerchantStatement;
import com.foodorder.merchant.mapper.MerchantAccountMapper;
import com.foodorder.merchant.mapper.MerchantFundLedgerMapper;
import com.foodorder.merchant.mapper.MerchantStatementMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;

/** Natural days in Shanghai; UTC database time and a per-merchant committed ledger watermark. */
@Service
@lombok.extern.slf4j.Slf4j
public class MerchantStatementService {
    public static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private final MerchantAccountMapper accounts;
    private final MerchantStatementMapper statements;
    private final MerchantFundLedgerMapper ledgers;
    private final MerchantFundLedgerService funds;
    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;

    public MerchantStatementService(
            MerchantAccountMapper accounts,
            MerchantStatementMapper statements,
            MerchantFundLedgerMapper ledgers,
            MerchantFundLedgerService funds,
            JdbcTemplate jdbc,
            PlatformTransactionManager manager) {
        this.accounts = accounts;
        this.statements = statements;
        this.ledgers = ledgers;
        this.funds = funds;
        this.jdbc = jdbc;
        tx = new TransactionTemplate(manager);
        tx.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
    }

    public Long start(Long merchantId, LocalDate period) {
        require(
                funds.ready() && merchantId != null && merchantId > 0 && period != null,
                "账单请求无效或能力未安装");
        return tx.execute(
                status -> {
                    accounts.ensureExists(merchantId);
                    accounts.selectByIdForUpdate(merchantId);
                    funds.opening(merchantId);
                    var existing =
                            statements.selectOne(
                                    new LambdaQueryWrapper<MerchantStatement>()
                                            .eq(MerchantStatement::getMerchantId, merchantId)
                                            .eq(MerchantStatement::getPeriodDate, period)
                                            .last("FOR UPDATE"));
                    if (existing != null) return existing.getId();
                    LocalDateTime start = utc(period),
                            end = utc(period.plusDays(1)),
                            now =
                                    jdbc.queryForObject(
                                            "SELECT UTC_TIMESTAMP(6)", LocalDateTime.class);
                    require(!end.isAfter(now), "账期尚未结束");
                    var previous =
                            statements.selectOne(
                                    new LambdaQueryWrapper<MerchantStatement>()
                                            .eq(MerchantStatement::getMerchantId, merchantId)
                                            .orderByDesc(MerchantStatement::getPeriodDate)
                                            .last("LIMIT 1 FOR UPDATE"));
                    require(
                            previous == null
                                    || "DONE".equals(previous.getStatus())
                                            && previous.getPeriodDate().isBefore(period),
                            "须先完成原账期，账单不可倒序生成");
                    // 手动和定时入口共用账户锁内的连续性校验，不能先生成较新账期再依赖倒序补账。
                    require(
                            previous == null || previous.getPeriodDate().plusDays(1).equals(period),
                            "账期必须连续，请先生成并完成上一账单的下一日");
                    Long cutoff =
                            jdbc.queryForObject(
                                    "SELECT COALESCE(MAX(id),0) FROM merchant_fund_ledger WHERE merchant_id=? AND create_time<?",
                                    Long.class,
                                    merchantId,
                                    end);
                    var first =
                            ledgers.selectOne(
                                    new LambdaQueryWrapper<MerchantFundLedger>()
                                            .eq(MerchantFundLedger::getMerchantId, merchantId)
                                            .le(MerchantFundLedger::getId, cutoff)
                                            .lt(MerchantFundLedger::getCreateTime, end)
                                            .apply(
                                                    "NOT EXISTS (SELECT 1 FROM merchant_statement_line sl WHERE sl.ledger_id=merchant_fund_ledger.id)")
                                            .orderByAsc(MerchantFundLedger::getId)
                                            .last("LIMIT 1"));
                    var last =
                            ledgers.selectOne(
                                    new LambdaQueryWrapper<MerchantFundLedger>()
                                            .eq(MerchantFundLedger::getMerchantId, merchantId)
                                            .le(MerchantFundLedger::getId, cutoff)
                                            .lt(MerchantFundLedger::getCreateTime, end)
                                            .orderByDesc(MerchantFundLedger::getId)
                                            .last("LIMIT 1"));
                    var earliest =
                            last == null
                                    ? ledgers.selectOne(
                                            new LambdaQueryWrapper<MerchantFundLedger>()
                                                    .eq(
                                                            MerchantFundLedger::getMerchantId,
                                                            merchantId)
                                                    .orderByAsc(MerchantFundLedger::getId)
                                                    .last("LIMIT 1"))
                                    : null;
                    String opening =
                            first != null
                                    ? first.getBeforeJson()
                                    : previous != null
                                            ? previous.getClosingJson()
                                            : last != null
                                                    ? last.getAfterJson()
                                                    : earliest != null
                                                            ? earliest.getBeforeJson()
                                                            : funds.write(
                                                                    funds.snapshot(merchantId));
                    String closing = last != null ? last.getAfterJson() : opening;
                    // If all historic facts were already billed, an empty period carries forward
                    // its previous closing.
                    if (first == null && previous != null) closing = opening;
                    var row = new MerchantStatement();
                    row.setMerchantId(merchantId);
                    row.setPeriodDate(period);
                    row.setTimeZone(ZONE.getId());
                    row.setStartUtc(start);
                    row.setEndUtc(end);
                    row.setCutoffId(cutoff);
                    row.setCursorId(0L);
                    row.setStatus("BUILDING");
                    row.setOpeningJson(opening);
                    row.setClosingJson(closing);
                    row.setCreateTime(now);
                    require(statements.insert(row) == 1, "账单批次保存失败");
                    return row.getId();
                });
    }

    /** One local transaction per bounded page. Restarting resumes the original cutoff and cursor. */
    public boolean buildPage(Long id, int limit) {
        require(funds.ready() && limit > 0 && limit <= 500, "账单批次无效");
        return Boolean.TRUE.equals(
                tx.execute(
                        status -> {
                            var row =
                                    statements.selectOne(
                                            new LambdaQueryWrapper<MerchantStatement>()
                                                    .eq(MerchantStatement::getId, id)
                                                    .last("FOR UPDATE"));
                            require(row != null, "账单不存在");
                            if ("DONE".equals(row.getStatus())) return true;
                            var page =
                                    ledgers.selectList(
                                            new LambdaQueryWrapper<MerchantFundLedger>()
                                                    .eq(
                                                            MerchantFundLedger::getMerchantId,
                                                            row.getMerchantId())
                                                    .gt(
                                                            MerchantFundLedger::getId,
                                                            row.getCursorId())
                                                    .le(
                                                            MerchantFundLedger::getId,
                                                            row.getCutoffId())
                                                    .lt(
                                                            MerchantFundLedger::getCreateTime,
                                                            row.getEndUtc())
                                                    .apply(
                                                            "NOT EXISTS (SELECT 1 FROM merchant_statement_line sl WHERE sl.ledger_id=merchant_fund_ledger.id)")
                                                    .orderByAsc(MerchantFundLedger::getId)
                                                    .last("LIMIT " + limit));
                            for (var fact : page) {
                                Long origin =
                                        fact.getOriginLedgerId() == null
                                                ? null
                                                : jdbc.queryForObject(
                                                        "SELECT MAX(statement_id) FROM merchant_statement_line WHERE ledger_id=?",
                                                        Long.class,
                                                        fact.getOriginLedgerId());
                                require(
                                        jdbc.update(
                                                        "INSERT INTO merchant_statement_line (ledger_id,statement_id,origin_statement_id) VALUES (?,?,?)",
                                                        fact.getId(),
                                                        id,
                                                        origin)
                                                == 1,
                                        "账单明细保存失败");
                                row.setCursorId(fact.getId());
                            }
                            if (page.size() < limit) {
                                row.setStatus("DONE");
                                row.setCompletedAt(
                                        jdbc.queryForObject(
                                                "SELECT UTC_TIMESTAMP(6)", LocalDateTime.class));
                            }
                            require(statements.updateById(row) == 1, "账单进度保存失败");
                            return "DONE".equals(row.getStatus());
                        }));
    }

    public void recover(int batches) {
        if (!funds.ready()) return;
        require(batches > 0 && batches <= 500, "账单扫描批次无效");
        for (var row :
                statements.selectList(
                        new LambdaQueryWrapper<MerchantStatement>()
                                .eq(MerchantStatement::getStatus, "BUILDING")
                                .orderByAsc(MerchantStatement::getId)
                                .last("LIMIT " + batches))) {
            try {
                buildPage(row.getId(), 100);
            } catch (RuntimeException error) {
                log.error("账单分页恢复失败，保留原进度等待重试，statementId={}", row.getId(), error);
            }
        }
    }

    public void generateClosedPeriods(int limit) {
        if (!funds.ready()) return;
        require(limit > 0 && limit <= 500, "账期扫描批次无效");
        var now = jdbc.queryForObject("SELECT UTC_TIMESTAMP(6)", LocalDateTime.class);
        var businessNow = now.toInstant(ZoneOffset.UTC).atZone(ZONE);
        if (businessNow.toLocalTime().isBefore(java.time.LocalTime.of(0, 10))) return;
        LocalDate period = businessNow.toLocalDate().minusDays(1);
        for (Long merchantId :
                jdbc.queryForList(
                        """
                SELECT c.merchant_id FROM merchant_fund_checkpoint c WHERE NOT EXISTS
                  (SELECT 1 FROM merchant_statement s WHERE s.merchant_id=c.merchant_id AND (s.status='BUILDING' OR s.period_date>=?))
                ORDER BY c.merchant_id LIMIT ?
                """,
                        Long.class,
                        period,
                        limit)) {
            try {
                LocalDate previous =
                        jdbc.queryForObject(
                                "SELECT MAX(period_date) FROM merchant_statement WHERE merchant_id=? AND status='DONE'",
                                LocalDate.class,
                                merchantId);
                // 停机可能遗漏多个账期；先续已完成账单的下一日，避免昨日账单阻断较早的补账。
                LocalDate next = previous == null ? period : previous.plusDays(1);
                if (!next.isAfter(period)) start(merchantId, next);
            } catch (RuntimeException error) {
                log.error("已结束账期生成失败，等待重试，merchantId={}", merchantId, error);
            }
        }
    }

    private static LocalDateTime utc(LocalDate date) {
        return LocalDateTime.ofInstant(date.atStartOfDay(ZONE).toInstant(), ZoneOffset.UTC);
    }

    private static void require(boolean value, String message) {
        if (!value) throw new BusinessException(409, message);
    }
}
