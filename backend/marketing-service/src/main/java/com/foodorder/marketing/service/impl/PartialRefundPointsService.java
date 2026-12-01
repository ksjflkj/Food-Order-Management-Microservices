package com.foodorder.marketing.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.foodorder.common.exception.BusinessException;
import com.foodorder.marketing.config.PartialPointsCapabilities;
import com.foodorder.marketing.dto.PointOrderRewardV2DTO;
import com.foodorder.marketing.dto.PointRefundV2DTO;
import com.foodorder.marketing.entity.PointAccount;
import com.foodorder.marketing.entity.PointAfterSaleAccount;
import com.foodorder.marketing.entity.PointAfterSaleAdjustment;
import com.foodorder.marketing.entity.PointCreditReserve;
import com.foodorder.marketing.entity.PointDebtOffset;
import com.foodorder.marketing.entity.PointOrderRewardFact;
import com.foodorder.marketing.entity.PointRecord;
import com.foodorder.marketing.mapper.PointAccountMapper;
import com.foodorder.marketing.mapper.PointAfterSaleAccountMapper;
import com.foodorder.marketing.mapper.PointAfterSaleAdjustmentMapper;
import com.foodorder.marketing.mapper.PointCreditReserveMapper;
import com.foodorder.marketing.mapper.PointDebtOffsetMapper;
import com.foodorder.marketing.mapper.PointOrderRewardFactMapper;
import com.foodorder.marketing.mapper.PointRecordMapper;
import com.foodorder.marketing.vo.PointAccountVO;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;

/** 积分按累计剩余商品实付净额撤回；已花完的积分独立待抵扣，奖励先后顺序不会丢失撤回意图。 */
@Service
@lombok.extern.slf4j.Slf4j
public class PartialRefundPointsService {
    private static final int MAX_CREDIT_RECOVERY_BATCH_SIZE = 100;
    private static final int CREDIT_RETRY_SECONDS = 60;
    private final PointAccountMapper accounts;
    private final PointRecordMapper records;
    private final PointAfterSaleAccountMapper debts;
    private final PointOrderRewardFactMapper facts;
    private final PointAfterSaleAdjustmentMapper adjustments;
    private final PointDebtOffsetMapper offsets;
    private final PointCreditReserveMapper reserves;
    private final TransactionTemplate transactions;
    private final boolean ready;

    public PartialRefundPointsService(
            PointAccountMapper accounts,
            PointRecordMapper records,
            PointAfterSaleAccountMapper debts,
            PointOrderRewardFactMapper facts,
            PointAfterSaleAdjustmentMapper adjustments,
            PointDebtOffsetMapper offsets,
            PointCreditReserveMapper reserves,
            PlatformTransactionManager manager,
            PartialPointsCapabilities capabilities) {
        this.accounts = accounts;
        this.records = records;
        this.debts = debts;
        this.facts = facts;
        this.adjustments = adjustments;
        this.offsets = offsets;
        this.reserves = reserves;
        transactions = new TransactionTemplate(manager);
        transactions.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        ready = capabilities.ready();
    }

    public void award(PointOrderRewardV2DTO command) {
        require(ready, "逐售后积分协议尚未迁移");
        identity(command.userId(), command.orderId(), command.requestNo());
        long goods = cents(command.goodsPaid());
        String digest =
                hash(List.of(command.userId(), command.orderId(), command.requestNo(), goods));
        transactions.executeWithoutResult(
                tx -> {
                    PointAccount account = lockAccount(command.userId());
                    PointOrderRewardFact fact = fact(command.userId(), command.orderId(), goods);
                    if (Boolean.TRUE.equals(fact.getAwardReceived())) {
                        require(fact.getAwardDigest().equals(digest), "奖励请求不能改变参数");
                        return;
                    }
                    int net = Math.toIntExact((goods - fact.getRefundedGoodsCents()) / 100);
                    int withheld =
                            withholdCreditForDebt(
                                    command.userId(), net, "ORDER_" + command.orderId());
                    changeAccount(account, net - withheld, net);
                    fact.setAwardReceived(true);
                    fact.setAwardRequestNo(command.requestNo());
                    fact.setAwardDigest(digest);
                    fact.setAwardedPoints(net);
                    fact.setUpdateTime(now());
                    require(facts.updateById(fact) == 1, "奖励基准保存失败");
                    record(
                            command.userId(),
                            "C_ORDER_REWARD",
                            net - withheld,
                            account,
                            "ORDER",
                            command.orderId(),
                            "按商品净额发放积分；抵扣及暂存来源单独记账");
                });
    }

    public void reverse(PointRefundV2DTO command) {
        require(ready, "逐售后积分协议尚未迁移");
        identity(command.userId(), command.orderId(), command.requestNo());
        require(
                command.afterSaleNo() != null
                        && command.afterSaleNo().matches("[A-Za-z0-9_-]{1,64}"),
                "售后来源无效");
        long goods = cents(command.goodsPaid()), refund = cents(command.goodsRefund());
        String digest =
                hash(
                        List.of(
                                command.userId(),
                                command.orderId(),
                                command.afterSaleNo(),
                                command.requestNo(),
                                goods,
                                refund));
        transactions.executeWithoutResult(
                tx -> {
                    PointAccount account = lockAccount(command.userId());
                    PointOrderRewardFact fact = fact(command.userId(), command.orderId(), goods);
                    PointAfterSaleAdjustment previous =
                            adjustments.selectOne(
                                    new LambdaQueryWrapper<PointAfterSaleAdjustment>()
                                            .eq(
                                                    PointAfterSaleAdjustment::getAfterSaleNo,
                                                    command.afterSaleNo())
                                            .last("FOR UPDATE"));
                    if (previous != null) {
                        require(previous.getRequestDigest().equals(digest), "积分效果请求不能改变参数");
                        return;
                    }
                    long total = Math.addExact(fact.getRefundedGoodsCents(), refund);
                    require(total <= goods, "商品退款累计超过原积分基数");
                    int reversed = Math.toIntExact(goods / 100 - (goods - total) / 100);
                    int delta = reversed - fact.getReversedPoints();
                    require(delta >= 0, "原积分累计异常");
                    boolean before = !Boolean.TRUE.equals(fact.getAwardReceived());
                    int cash = before ? 0 : Math.min(Math.max(0, account.getBalance()), delta),
                            debt = before ? 0 : delta - cash;
                    if (!before) {
                        changeAccount(account, -cash, -delta);
                        if (debt > 0) {
                            PointAfterSaleAccount balance = debtAccount(command.userId());
                            balance.setPendingDebt(Math.addExact(balance.getPendingDebt(), debt));
                            balance.setUpdateTime(now());
                            require(debts.updateById(balance) == 1, "待抵扣积分保存失败");
                        }
                    }
                    fact.setRefundedGoodsCents(total);
                    fact.setReversedPoints(reversed);
                    fact.setUpdateTime(now());
                    require(facts.updateById(fact) == 1, "积分撤回栅栏保存失败");
                    PointAfterSaleAdjustment adjustment = new PointAfterSaleAdjustment();
                    adjustment.setAfterSaleNo(command.afterSaleNo());
                    adjustment.setOrderId(command.orderId());
                    adjustment.setUserId(command.userId());
                    adjustment.setRequestNo(command.requestNo());
                    adjustment.setRequestDigest(digest);
                    adjustment.setGoodsRefundCents(refund);
                    adjustment.setReversedPoints(delta);
                    adjustment.setBalanceDebit(cash);
                    adjustment.setDebtAdded(debt);
                    adjustment.setRemainingDebt(debt);
                    adjustment.setBeforeAward(before);
                    adjustment.setCreateTime(now());
                    adjustment.setUpdateTime(now());
                    require(adjustments.insert(adjustment) == 1, "积分调整保存失败");
                    record(
                            command.userId(),
                            "C_REFUND_REVERSE",
                            -cash,
                            account,
                            "AFTER_SALE",
                            adjustment.getId(),
                            before ? "奖励未到，按退款事实净发" : "原奖励撤回，不足部分待抵扣");
                });
    }

    public void requireLegacyOrder(Long orderId) {
        if (ready
                && facts.selectOne(
                                new LambdaQueryWrapper<PointOrderRewardFact>()
                                        .eq(PointOrderRewardFact::getOrderId, orderId)
                                        .last("FOR UPDATE"))
                        != null) throw new BusinessException(409, "订单已固定逐售后积分协议");
    }

    /** 调用方先锁 point_account；返回本次抵扣及暂存之和，均不能进入可用余额。 */
    public int withholdCreditForDebt(Long userId, int points, String source) {
        if (!ready || points == 0) return 0;
        require(points > 0 && source != null && source.matches("[A-Za-z0-9_-]{1,100}"), "积分入账来源无效");
        PointAfterSaleAccount account = debtAccount(userId);
        int offset = offsetDebt(userId, points, source, account), left = points - offset;
        if (left > 0 && account.getPendingDebt() > 0) {
            // 一批结束不等于债务清零；连超出债务的剩余奖励也先保留，直到可证明追偿已完成。
            var reserve = new PointCreditReserve();
            reserve.setUserId(userId);
            reserve.setCreditSource(source);
            reserve.setReservedPoints(left);
            reserve.setRemainingPoints(left);
            reserve.setReleasedPoints(0);
            reserve.setNextCheckAt(now());
            reserve.setCreateTime(now());
            reserve.setUpdateTime(now());
            require(reserves.insert(reserve) == 1, "积分暂存来源保存失败");
            return points;
        }
        return offset;
    }

    private int offsetDebt(Long userId, int points, String source, PointAfterSaleAccount account) {
        int left = Math.min(points, account.getPendingDebt()), offset = left;
        if (left == 0) return 0;
        for (PointAfterSaleAdjustment debt : adjustments.lockDebts(userId)) {
            int part = Math.min(left, debt.getRemainingDebt());
            debt.setRemainingDebt(debt.getRemainingDebt() - part);
            debt.setUpdateTime(now());
            require(adjustments.updateById(debt) == 1, "积分债务抵扣失败");
            PointDebtOffset audit = new PointDebtOffset();
            audit.setAdjustmentId(debt.getId());
            audit.setUserId(userId);
            audit.setOffsetPoints(part);
            audit.setCreditSource(source);
            audit.setCreateTime(now());
            require(offsets.insert(audit) == 1, "积分抵扣审计保存失败");
            left -= part;
            if (left == 0) break;
        }
        offset -= left;
        account.setPendingDebt(account.getPendingDebt() - offset);
        account.setUpdateTime(now());
        require(debts.updateById(account) == 1, "待抵扣余额保存失败");
        return offset;
    }

    /** 兑换与新退款共用账户锁；历史异常的正余额也不能绕过未清追偿。 */
    public void requireDebtCleared(Long userId) {
        if (ready) require(debtAccount(userId).getPendingDebt() == 0, "尚有售后积分待抵扣，暂不可兑换");
    }

    public int recoverCredits(int limit) {
        if (!ready) return 0;
        int completed = 0, bounded = Math.max(1, Math.min(MAX_CREDIT_RECOVERY_BATCH_SIZE, limit));
        for (var candidate : reserves.selectDue(now(), bounded)) {
            try {
                var instant = now();
                if (reserves.claim(
                                candidate.getId(),
                                instant,
                                instant.plusSeconds(CREDIT_RETRY_SECONDS))
                        != 1) continue;
                if (Boolean.TRUE.equals(transactions.execute(tx -> recoverCredit(candidate))))
                    completed++;
            } catch (RuntimeException failure) {
                log.warn("积分暂存恢复失败，保留原来源等待重试，reserveId={}", candidate.getId(), failure);
            }
        }
        return completed;
    }

    private boolean recoverCredit(PointCreditReserve candidate) {
        var account = lockAccount(candidate.getUserId());
        var reserve = reserves.lock(candidate.getId());
        require(
                reserve != null && Objects.equals(reserve.getUserId(), account.getUserId()),
                "积分暂存归属异常");
        if (reserve.getRemainingPoints() == 0) return false;
        var debt = debtAccount(account.getUserId());
        int offset =
                offsetDebt(
                        account.getUserId(),
                        reserve.getRemainingPoints(),
                        reserve.getCreditSource(),
                        debt);
        int left = reserve.getRemainingPoints() - offset,
                released = debt.getPendingDebt() == 0 ? left : 0;
        if (released > 0) {
            // 原奖励已计入 total_earned；恢复只挪回余额，不能重复发奖。
            changeAccount(account, released, 0);
            record(
                    account.getUserId(),
                    "C_CREDIT_RELEASE",
                    released,
                    account,
                    "POINT_CREDIT",
                    reserve.getId(),
                    "原暂存奖励在追偿完成后转入余额");
        }
        reserve.setRemainingPoints(left - released);
        reserve.setReleasedPoints(Math.addExact(reserve.getReleasedPoints(), released));
        reserve.setUpdateTime(now());
        require(reserves.updateById(reserve) == 1, "积分暂存恢复保存失败");
        return offset > 0 || released > 0;
    }

    public PointAccountVO enrich(PointAccountVO view) {
        if (ready) {
            var account = debts.selectById(view.getUserId());
            if (account != null) view.setPendingDeduction(account.getPendingDebt());
            view.setPendingCredit(reserves.pendingPoints(view.getUserId()));
        }
        return view;
    }

    private PointAfterSaleAccount debtAccount(Long userId) {
        PointAfterSaleAccount account =
                debts.selectOne(
                        new LambdaQueryWrapper<PointAfterSaleAccount>()
                                .eq(PointAfterSaleAccount::getUserId, userId)
                                .last("FOR UPDATE"));
        if (account == null) {
            account = new PointAfterSaleAccount();
            account.setUserId(userId);
            account.setPendingDebt(0);
            account.setUpdateTime(now());
            require(debts.insert(account) == 1, "待抵扣账户保存失败");
        }
        return account;
    }

    private PointOrderRewardFact fact(Long userId, Long orderId, long goods) {
        PointOrderRewardFact fact =
                facts.selectOne(
                        new LambdaQueryWrapper<PointOrderRewardFact>()
                                .eq(PointOrderRewardFact::getOrderId, orderId)
                                .last("FOR UPDATE"));
        if (fact != null) {
            require(
                    fact.getUserId().equals(userId) && fact.getGoodsPaidCents() == goods,
                    "订单原积分身份或金额已变化");
            return fact;
        }
        require(
                records.selectOrderRecordForUpdate(userId, orderId, "ORDER_REWARD") == null
                        && records.selectOrderRecordForUpdate(userId, orderId, "REFUND_DEDUCT")
                                == null,
                "历史积分不可改用新协议");
        fact = new PointOrderRewardFact();
        fact.setOrderId(orderId);
        fact.setUserId(userId);
        fact.setGoodsPaidCents(goods);
        fact.setRefundedGoodsCents(0L);
        fact.setReversedPoints(0);
        fact.setAwardReceived(false);
        fact.setAwardedPoints(0);
        fact.setCreateTime(now());
        fact.setUpdateTime(now());
        require(facts.insert(fact) == 1, "原积分基准保存失败");
        return fact;
    }

    private PointAccount lockAccount(Long userId) {
        accounts.ensureExists(userId);
        return accounts.selectByUserIdForUpdate(userId);
    }

    private void changeAccount(PointAccount account, int balanceDelta, int earnedDelta) {
        int balance = Math.addExact(account.getBalance(), balanceDelta),
                earned = Math.addExact(account.getTotalEarned(), earnedDelta);
        require(
                accounts.update(
                                null,
                                new UpdateWrapper<PointAccount>()
                                        .eq("user_id", account.getUserId())
                                        .set("balance", balance)
                                        .set("total_earned", earned)
                                        .set("update_time", now()))
                        == 1,
                "积分账户更新失败");
        account.setBalance(balance);
        account.setTotalEarned(earned);
    }

    private void record(
            Long userId,
            String kind,
            int cash,
            PointAccount account,
            String bizType,
            Long bizId,
            String note) {
        PointRecord record = new PointRecord();
        record.setUserId(userId);
        record.setChangeType(kind);
        record.setChangePoints(cash);
        record.setBalanceAfter(account.getBalance());
        record.setBizType(bizType);
        record.setBizId(bizId);
        record.setRemark(note);
        record.setCreateTime(now());
        require(records.insert(record) == 1, "积分流水保存失败");
    }

    private static void identity(Long userId, Long orderId, String request) {
        require(
                userId != null
                        && userId > 0
                        && orderId != null
                        && orderId > 0
                        && request != null
                        && request.matches("[A-Za-z0-9_-]{1,100}"),
                "积分来源参数无效");
    }

    private static long cents(BigDecimal value) {
        require(
                value != null
                        && value.signum() >= 0
                        && value.compareTo(new BigDecimal("99999999.99")) <= 0,
                "积分商品基数无效");
        try {
            return value.movePointRight(2).longValueExact();
        } catch (ArithmeticException ex) {
            throw new BusinessException(409, "商品金额精度须为分");
        }
    }

    private static String hash(Object value) {
        try {
            return HexFormat.of()
                    .formatHex(
                            MessageDigest.getInstance("SHA-256")
                                    .digest(value.toString().getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new BusinessException(409, message);
    }

    private static LocalDateTime now() {
        return LocalDateTime.now();
    }
}
