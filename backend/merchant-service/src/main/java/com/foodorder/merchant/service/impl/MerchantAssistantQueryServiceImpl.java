package com.foodorder.merchant.service.impl;

import com.foodorder.common.exception.BusinessException;
import com.foodorder.common.client.OwnerMerchantPageSupport;
import com.foodorder.merchant.config.MerchantOwnerQueryProperties;
import com.foodorder.merchant.entity.Merchant;
import com.foodorder.merchant.entity.MerchantSettlementRecord;
import com.foodorder.merchant.mapper.MerchantAccountMapper;
import com.foodorder.merchant.mapper.MerchantMapper;
import com.foodorder.merchant.mapper.MerchantSettlementRecordMapper;
import com.foodorder.merchant.mapper.MerchantWithdrawMapper;
import com.foodorder.merchant.mapper.projection.MerchantAssistantSettlementAggregate;
import com.foodorder.merchant.service.MerchantAssistantQueryService;
import com.foodorder.merchant.vo.MerchantAssistantSettlementRecordVO;
import com.foodorder.merchant.vo.MerchantAssistantSettlementSummaryVO;
import com.foodorder.merchant.vo.MerchantAssistantStoreVO;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.LongSupplier;
import java.util.stream.Collectors;

@Service
@Transactional(readOnly = true, isolation = org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
public class MerchantAssistantQueryServiceImpl implements MerchantAssistantQueryService {
    private static final Set<Integer> ALLOWED_DAYS = Set.of(7, 30, 90);
    private static final int DEFAULT_DAYS = 30;
    private static final int DEFAULT_RECENT_LIMIT = 5;
    private static final int MAX_RECENT_LIMIT = 5;
    private static final int MERCHANT_ID_BATCH_SIZE = 100;
    private static final Duration DEFAULT_SETTLEMENT_SUMMARY_DEADLINE = Duration.ofSeconds(4);
    private static final Duration MAX_SETTLEMENT_SUMMARY_DEADLINE = Duration.ofSeconds(30);
    private static final String SETTLEMENT_SUMMARY_TIMEOUT_MESSAGE = "结算汇总查询超时，请稍后重试";

    private final MerchantMapper merchantMapper;
    private final MerchantAccountMapper merchantAccountMapper;
    private final MerchantSettlementRecordMapper settlementRecordMapper;
    private final MerchantWithdrawMapper merchantWithdrawMapper;
    private final MerchantOwnerQueryProperties ownerQueryProperties;
    private final long settlementSummaryDeadlineNanos;
    private final LongSupplier nanoTime;
    private final MerchantFundLedgerService fundLedger;
    private final MerchantWithdrawalQueryService withdrawalQueries;

    public MerchantAssistantQueryServiceImpl(
            MerchantMapper merchantMapper,
            MerchantAccountMapper merchantAccountMapper,
            MerchantSettlementRecordMapper settlementRecordMapper,
            MerchantWithdrawMapper merchantWithdrawMapper
    ) {
        this(merchantMapper, merchantAccountMapper, settlementRecordMapper, merchantWithdrawMapper,
                DEFAULT_SETTLEMENT_SUMMARY_DEADLINE, System::nanoTime,
                new MerchantOwnerQueryProperties(100));
    }

    @Autowired
    public MerchantAssistantQueryServiceImpl(
            MerchantMapper merchantMapper,
            MerchantAccountMapper merchantAccountMapper,
            MerchantSettlementRecordMapper settlementRecordMapper,
            MerchantWithdrawMapper merchantWithdrawMapper,
            @Value("${foodorder.merchant-assistant-settlement.deadline:4s}") Duration settlementSummaryDeadline,
            MerchantOwnerQueryProperties ownerQueryProperties,
            MerchantFundLedgerService fundLedger,
            MerchantWithdrawalQueryService withdrawalQueries
    ) {
        this(merchantMapper, merchantAccountMapper, settlementRecordMapper, merchantWithdrawMapper,
                settlementSummaryDeadline, System::nanoTime, ownerQueryProperties, fundLedger, withdrawalQueries);
    }

    public MerchantAssistantQueryServiceImpl(
            MerchantMapper merchantMapper,
            MerchantAccountMapper merchantAccountMapper,
            MerchantSettlementRecordMapper settlementRecordMapper,
            MerchantWithdrawMapper merchantWithdrawMapper,
            @Value("${foodorder.merchant-assistant-settlement.deadline:4s}") Duration settlementSummaryDeadline,
            MerchantOwnerQueryProperties ownerQueryProperties
    ) {
        this(merchantMapper, merchantAccountMapper, settlementRecordMapper, merchantWithdrawMapper,
                settlementSummaryDeadline, System::nanoTime, ownerQueryProperties, null, null);
    }

    MerchantAssistantQueryServiceImpl(
            MerchantMapper merchantMapper,
            MerchantAccountMapper merchantAccountMapper,
            MerchantSettlementRecordMapper settlementRecordMapper,
            MerchantWithdrawMapper merchantWithdrawMapper,
            Duration settlementSummaryDeadline,
            LongSupplier nanoTime
    ) {
        this(merchantMapper, merchantAccountMapper, settlementRecordMapper, merchantWithdrawMapper,
                settlementSummaryDeadline, nanoTime, new MerchantOwnerQueryProperties(100));
    }

    MerchantAssistantQueryServiceImpl(
            MerchantMapper merchantMapper,
            MerchantAccountMapper merchantAccountMapper,
            MerchantSettlementRecordMapper settlementRecordMapper,
            MerchantWithdrawMapper merchantWithdrawMapper,
            Duration settlementSummaryDeadline,
            LongSupplier nanoTime,
            MerchantOwnerQueryProperties ownerQueryProperties
    ) {
        this(merchantMapper, merchantAccountMapper, settlementRecordMapper, merchantWithdrawMapper,
                settlementSummaryDeadline, nanoTime, ownerQueryProperties, null, null);
    }

    MerchantAssistantQueryServiceImpl(
            MerchantMapper merchantMapper,
            MerchantAccountMapper merchantAccountMapper,
            MerchantSettlementRecordMapper settlementRecordMapper,
            MerchantWithdrawMapper merchantWithdrawMapper,
            Duration settlementSummaryDeadline,
            LongSupplier nanoTime,
            MerchantOwnerQueryProperties ownerQueryProperties,
            MerchantFundLedgerService fundLedger,
            MerchantWithdrawalQueryService withdrawalQueries
    ) {
        this.merchantMapper = merchantMapper;
        this.merchantAccountMapper = merchantAccountMapper;
        this.settlementRecordMapper = settlementRecordMapper;
        this.merchantWithdrawMapper = merchantWithdrawMapper;
        this.ownerQueryProperties = ownerQueryProperties == null
                ? new MerchantOwnerQueryProperties(100) : ownerQueryProperties;
        this.settlementSummaryDeadlineNanos = requireSettlementSummaryDeadline(settlementSummaryDeadline);
        this.nanoTime = nanoTime == null ? System::nanoTime : nanoTime;
        this.fundLedger = fundLedger;
        this.withdrawalQueries = withdrawalQueries;
    }

    @Override
    public List<MerchantAssistantStoreVO> listOwnedStores(Long actorId) {
        requireActor(actorId);
        int responseLimit = ownerQueryProperties.responseLimit();
        List<MerchantAssistantStoreVO> stores = mapStoreRows(
                merchantMapper.selectOwnedAssistantStoresPage(actorId, 0L, responseLimit + 1), 0L
        );
        if (stores.size() > responseLimit) {
            throw new BusinessException(413, "名下门店数量超过单次查询上限，请使用分页接口");
        }
        return stores;
    }

    @Override
    public List<MerchantAssistantStoreVO> listOwnedStoresPage(Long actorId, Long afterId, Integer limit) {
        requireActor(actorId);
        long cursor = requireAfterId(afterId);
        int safeLimit = requirePageLimit(limit);
        return mapStoreRows(merchantMapper.selectOwnedAssistantStoresPage(actorId, cursor, safeLimit), cursor);
    }

    private List<MerchantAssistantStoreVO> mapStoreRows(List<Merchant> rows, long afterId) {
        if (rows == null || rows.isEmpty()) {
            return List.of();
        }
        long previousId = afterId;
        List<MerchantAssistantStoreVO> stores = new ArrayList<>(rows.size());
        for (Merchant row : rows) {
            if (row == null || row.getId() == null || row.getId() <= previousId) {
                throw new BusinessException(503, "店铺分页响应游标无效");
            }
            stores.add(toStoreView(row));
            previousId = row.getId();
        }
        return List.copyOf(stores);
    }

    private long requireAfterId(Long afterId) {
        long value = afterId == null ? 0L : afterId;
        if (value < 0) {
            throw new BusinessException(400, "afterId不能小于0");
        }
        return value;
    }

    private int requirePageLimit(Integer limit) {
        int value = limit == null ? ownerQueryProperties.responseLimit() : limit;
        if (value < 1 || value > ownerQueryProperties.responseLimit()) {
            throw new BusinessException(400,
                    "查询数量必须在1到" + ownerQueryProperties.responseLimit() + "之间");
        }
        return value;
    }

    @Override
    public MerchantAssistantSettlementSummaryVO getSettlementSummary(
            Long actorId,
            Long merchantId,
            Integer days,
            Integer recentLimit
    ) {
        long deadlineNanos = settlementSummaryDeadlineNanos();
        requireActor(actorId);
        int safeDays = requireDays(days);
        int safeRecentLimit = requireRecentLimit(recentLimit);
        if (merchantId != null && merchantId <= 0) {
            throw new BusinessException(400, "店铺标识不合法");
        }

        List<Merchant> ownedMerchants = activeOwnedMerchants(actorId, deadlineNanos);
        if (merchantId != null) {
            ownedMerchants = ownedMerchants.stream()
                    .filter(merchant -> merchantId.equals(merchant.getId()))
                    .toList();
            if (ownedMerchants.isEmpty()) {
                throw new BusinessException(403, "无权查询该店铺结算数据");
            }
        }

        LocalDateTime queriedAt = LocalDateTime.now();
        LocalDateTime periodStart = LocalDate.now().minusDays(safeDays - 1L).atStartOfDay();
        MerchantAssistantSettlementSummaryVO summary = emptySummary(
                safeDays, periodStart, queriedAt, ownedMerchants.size()
        );
        if (ownedMerchants.isEmpty()) {
            requireSettlementSummaryTimeRemaining(deadlineNanos);
            return summary;
        }

        List<Long> merchantIds = ownedMerchants.stream().map(Merchant::getId).toList();
        MerchantAssistantSettlementAggregate accountAggregate = new MerchantAssistantSettlementAggregate();
        MerchantAssistantSettlementAggregate periodAggregate = new MerchantAssistantSettlementAggregate();
        MerchantAssistantSettlementAggregate pendingAggregate = new MerchantAssistantSettlementAggregate();
        List<MerchantSettlementRecord> recentRecords = new ArrayList<>();
        for (List<Long> batch : merchantIdBatches(merchantIds)) {
            requireSettlementSummaryTimeRemaining(deadlineNanos);
            MerchantAssistantSettlementAggregate accountBatch = merchantAccountMapper.selectAssistantAggregate(batch);
            requireSettlementSummaryTimeRemaining(deadlineNanos);
            mergeAggregate(accountAggregate, accountBatch, AggregateKind.ACCOUNT);

            requireSettlementSummaryTimeRemaining(deadlineNanos);
            MerchantAssistantSettlementAggregate periodBatch =
                    settlementRecordMapper.selectAssistantPeriodAggregate(batch, periodStart);
            requireSettlementSummaryTimeRemaining(deadlineNanos);
            mergeAggregate(periodAggregate, periodBatch, AggregateKind.PERIOD);

            requireSettlementSummaryTimeRemaining(deadlineNanos);
            MerchantAssistantSettlementAggregate pendingBatch =
                    merchantWithdrawMapper.selectAssistantPendingAggregate(batch);
            requireSettlementSummaryTimeRemaining(deadlineNanos);
            mergeAggregate(pendingAggregate, pendingBatch, AggregateKind.PENDING);

            requireSettlementSummaryTimeRemaining(deadlineNanos);
            recentRecords.addAll(recentRecords(batch, periodStart, safeRecentLimit));
            requireSettlementSummaryTimeRemaining(deadlineNanos);
        }
        applyAccountAggregate(summary, accountAggregate);
        applyPeriodAggregate(summary, periodAggregate);
        applyPendingAggregate(summary, pendingAggregate);
        if (fundLedger!=null) for (List<Long> batch:merchantIdBatches(merchantIds)) {
            requireSettlementSummaryTimeRemaining(deadlineNanos);fundLedger.enrichAssistant(summary,batch,periodStart);
        }
        summary.setRecentRecords(toRecentRecordViews(ownedMerchants, recentRecords, safeRecentLimit));
        if (withdrawalQueries!=null && withdrawalQueries.ready()) {
            var queues=new java.util.LinkedHashMap<String,com.foodorder.merchant.vo.MerchantWithdrawalOverviewVO.Bucket>();
            BigDecimal held=BigDecimal.ZERO;
            java.time.OffsetDateTime lastQueriedAt=null;
            for (List<Long> batch:merchantIdBatches(merchantIds)) {
                requireSettlementSummaryTimeRemaining(deadlineNanos);
                var overview=withdrawalQueries.overviewForMerchants(batch);
                overview.queues().forEach((key,value)->queues.merge(key,value,(a,b)->
                        new com.foodorder.merchant.vo.MerchantWithdrawalOverviewVO.Bucket(a.count()+b.count(),a.amount().add(b.amount()))));
                held=held.add(overview.attributedHoldAmount()); lastQueriedAt=overview.queriedAt();
            }
            summary.setWithdrawalOverview(new com.foodorder.merchant.vo.MerchantWithdrawalOverviewVO(java.util.Map.copyOf(queues),held,lastQueriedAt));
        }
        requireSettlementSummaryTimeRemaining(deadlineNanos);
        return summary;
    }

    private long settlementSummaryDeadlineNanos() {
        return nanoTime.getAsLong() + settlementSummaryDeadlineNanos;
    }

    private void requireSettlementSummaryTimeRemaining(long deadlineNanos) {
        if (deadlineNanos - nanoTime.getAsLong() <= 0) {
            throw new BusinessException(503, SETTLEMENT_SUMMARY_TIMEOUT_MESSAGE);
        }
    }

    private static long requireSettlementSummaryDeadline(Duration deadline) {
        if (deadline == null || deadline.isZero() || deadline.isNegative()) {
            throw new IllegalArgumentException("settlementSummaryDeadline must be positive");
        }
        if (deadline.compareTo(MAX_SETTLEMENT_SUMMARY_DEADLINE) > 0) {
            throw new IllegalArgumentException("settlementSummaryDeadline must not exceed 30 seconds");
        }
        return deadline.toNanos();
    }

    private List<Merchant> activeOwnedMerchants(Long actorId, long deadlineNanos) {
        List<Merchant> merchants = new ArrayList<>();
        long afterId = 0L;
        int pages = 0;
        while (true) {
            requireSettlementSummaryTimeRemaining(deadlineNanos);
            boolean overflowProbe = pages == OwnerMerchantPageSupport.MAX_PAGES;
            int queryLimit = overflowProbe ? 1 : MERCHANT_ID_BATCH_SIZE;
            List<Merchant> batch = merchantMapper.selectActiveOwnerMerchantsPage(
                    actorId, afterId, queryLimit
            );
            requireSettlementSummaryTimeRemaining(deadlineNanos);
            if (batch == null || batch.isEmpty()) {
                return merchants;
            }
            if (batch.size() > queryLimit) {
                throw new BusinessException(503, "店铺分页响应超过约定上限");
            }
            long nextAfterId = afterId;
            for (Merchant merchant : batch) {
                if (merchant == null || merchant.getId() == null || merchant.getId() <= nextAfterId) {
                    throw new BusinessException(503, "店铺分页响应游标无效");
                }
                nextAfterId = merchant.getId();
            }
            if (overflowProbe) {
                throw new BusinessException(413, "名下门店数量超过分页收集上限");
            }
            merchants.addAll(batch);
            pages++;
            if (batch.size() < queryLimit) {
                return merchants;
            }
            afterId = nextAfterId;
        }
    }

    private List<MerchantSettlementRecord> recentRecords(
            List<Long> merchantIds,
            LocalDateTime periodStart,
            int recentLimit
    ) {
        List<MerchantSettlementRecord> records = settlementRecordMapper.selectAssistantRecentRecords(
                merchantIds, periodStart, recentLimit
        );
        return records == null ? List.of() : records;
    }

    private List<MerchantAssistantSettlementRecordVO> toRecentRecordViews(
            List<Merchant> merchants,
            List<MerchantSettlementRecord> records,
            int recentLimit
    ) {
        Map<Long, Merchant> merchantById = merchants.stream()
                .collect(Collectors.toMap(Merchant::getId, Function.identity()));
        return records.stream()
                .filter(record -> record != null)
                .sorted(Comparator
                        .comparing(MerchantSettlementRecord::getCreateTime,
                                Comparator.nullsLast(Comparator.reverseOrder()))
                        .thenComparing(MerchantSettlementRecord::getId,
                                Comparator.nullsLast(Comparator.reverseOrder())))
                .limit(recentLimit)
                .map(record -> new MerchantAssistantSettlementRecordVO(
                        record.getId(),
                        record.getMerchantId(),
                        merchantName(merchantById.get(record.getMerchantId())),
                        record.getType(),
                        money(record.getAmount()),
                        record.getCreateTime()
                ))
                .toList();
    }

    private List<List<Long>> merchantIdBatches(List<Long> merchantIds) {
        List<List<Long>> batches = new ArrayList<>();
        for (int start = 0; start < merchantIds.size(); start += MERCHANT_ID_BATCH_SIZE) {
            batches.add(merchantIds.subList(
                    start, Math.min(start + MERCHANT_ID_BATCH_SIZE, merchantIds.size())
            ));
        }
        return batches;
    }

    private void mergeAggregate(
            MerchantAssistantSettlementAggregate target,
            MerchantAssistantSettlementAggregate source,
            AggregateKind kind
    ) {
        if (source == null) {
            return;
        }
        if (kind == AggregateKind.ACCOUNT) {
            target.setAvailableBalance(add(target.getAvailableBalance(), source.getAvailableBalance()));
            target.setPendingBalance(add(target.getPendingBalance(), source.getPendingBalance()));
            target.setSettledAmount(add(target.getSettledAmount(), source.getSettledAmount()));
            target.setWithdrawnAmount(add(target.getWithdrawnAmount(), source.getWithdrawnAmount()));
        } else if (kind == AggregateKind.PERIOD) {
            target.setPeriodSettlementAmount(add(target.getPeriodSettlementAmount(), source.getPeriodSettlementAmount()));
            target.setPeriodRefundAmount(add(target.getPeriodRefundAmount(), source.getPeriodRefundAmount()));
            target.setPeriodWithdrawnAmount(add(target.getPeriodWithdrawnAmount(), source.getPeriodWithdrawnAmount()));
        } else {
            target.setPendingWithdrawCount(add(target.getPendingWithdrawCount(), source.getPendingWithdrawCount()));
            target.setPendingWithdrawAmount(add(target.getPendingWithdrawAmount(), source.getPendingWithdrawAmount()));
        }
    }

    private BigDecimal add(BigDecimal left, BigDecimal right) {
        return (left == null ? BigDecimal.ZERO : left)
                .add(right == null ? BigDecimal.ZERO : right);
    }

    private Long add(Long left, Long right) {
        return (left == null ? 0L : left) + (right == null ? 0L : right);
    }

    private enum AggregateKind {
        ACCOUNT,
        PERIOD,
        PENDING
    }

    private MerchantAssistantStoreVO toStoreView(Merchant merchant) {
        return new MerchantAssistantStoreVO(
                merchant.getId(),
                merchant.getShopName(),
                approvalStatus(merchant.getStatus()),
                Integer.valueOf(1).equals(merchant.getIsOpen()),
                money(merchant.getRating()),
                merchant.getUpdateTime()
        );
    }

    private String approvalStatus(Integer status) {
        if (status == null) {
            return "UNKNOWN";
        }
        return switch (status) {
            case 0 -> "PENDING_REVIEW";
            case 1 -> "ACTIVE";
            case 2 -> "DISABLED";
            case 3 -> "REJECTED";
            default -> "UNKNOWN";
        };
    }

    private String merchantName(Merchant merchant) {
        return merchant == null || merchant.getShopName() == null ? "" : merchant.getShopName();
    }

    private MerchantAssistantSettlementSummaryVO emptySummary(
            int days,
            LocalDateTime periodStart,
            LocalDateTime queriedAt,
            int merchantCount
    ) {
        MerchantAssistantSettlementSummaryVO summary = new MerchantAssistantSettlementSummaryVO();
        summary.setDays(days);
        summary.setPeriodStart(periodStart);
        summary.setQueriedAt(queriedAt);
        summary.setMerchantCount(merchantCount);
        return summary;
    }

    private void applyAccountAggregate(
            MerchantAssistantSettlementSummaryVO summary,
            MerchantAssistantSettlementAggregate aggregate
    ) {
        if (aggregate == null) {
            return;
        }
        summary.setAvailableBalance(money(aggregate.getAvailableBalance()));
        summary.setPendingBalance(money(aggregate.getPendingBalance()));
        summary.setSettledAmount(money(aggregate.getSettledAmount()));
        summary.setWithdrawnAmount(money(aggregate.getWithdrawnAmount()));
    }

    private void applyPeriodAggregate(
            MerchantAssistantSettlementSummaryVO summary,
            MerchantAssistantSettlementAggregate aggregate
    ) {
        if (aggregate == null) {
            return;
        }
        summary.setPeriodSettlementAmount(money(aggregate.getPeriodSettlementAmount()));
        summary.setPeriodRefundAmount(money(aggregate.getPeriodRefundAmount()));
        summary.setPeriodWithdrawnAmount(money(aggregate.getPeriodWithdrawnAmount()));
    }

    private void applyPendingAggregate(
            MerchantAssistantSettlementSummaryVO summary,
            MerchantAssistantSettlementAggregate aggregate
    ) {
        if (aggregate == null) {
            return;
        }
        summary.setPendingWithdrawCount(aggregate.getPendingWithdrawCount() == null
                ? 0L : aggregate.getPendingWithdrawCount());
        summary.setPendingWithdrawAmount(money(aggregate.getPendingWithdrawAmount()));
    }

    private Long requireActor(Long actorId) {
        if (actorId == null || actorId <= 0) {
            throw new BusinessException(400, "用户身份不合法");
        }
        return actorId;
    }

    private int requireDays(Integer days) {
        int value = days == null ? DEFAULT_DAYS : days;
        if (!ALLOWED_DAYS.contains(value)) {
            throw new BusinessException(400, "结算周期仅支持7、30或90天");
        }
        return value;
    }

    private int requireRecentLimit(Integer recentLimit) {
        int value = recentLimit == null ? DEFAULT_RECENT_LIMIT : recentLimit;
        if (value < 1 || value > MAX_RECENT_LIMIT) {
            throw new BusinessException(400, "近期流水数量必须在1到5之间");
        }
        return value;
    }

    private BigDecimal money(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }
}
