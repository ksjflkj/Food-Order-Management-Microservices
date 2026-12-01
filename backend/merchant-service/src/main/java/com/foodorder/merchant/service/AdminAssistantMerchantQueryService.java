package com.foodorder.merchant.service;

import com.foodorder.common.exception.BusinessException;
import com.foodorder.merchant.entity.Merchant;
import com.foodorder.merchant.entity.MerchantSettlementRecord;
import com.foodorder.merchant.entity.MerchantWithdraw;
import com.foodorder.merchant.mapper.MerchantMapper;
import com.foodorder.merchant.mapper.MerchantSettlementRecordMapper;
import com.foodorder.merchant.mapper.MerchantWithdrawMapper;
import com.foodorder.merchant.mapper.projection.AdminAssistantWithdrawAggregate;
import com.foodorder.merchant.service.impl.MerchantWithdrawalQueryService;
import com.foodorder.merchant.vo.AdminAssistantMerchantReviewQueueVO;
import com.foodorder.merchant.vo.AdminAssistantSettlementHealthVO;
import com.foodorder.merchant.vo.AdminAssistantWithdrawQueueVO;
import com.foodorder.merchant.vo.AdminSettlementSummaryVO;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@Transactional(readOnly = true, isolation = org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
public class AdminAssistantMerchantQueryService {
    private static final String WITHDRAW_PENDING = "PENDING";
    private static final int DEFAULT_LIMIT = 5;
    private static final int MAX_LIMIT = 10;

    private final MerchantMapper merchantMapper;
    private final MerchantWithdrawMapper merchantWithdrawMapper;
    private final MerchantSettlementRecordMapper settlementRecordMapper;
    private final MerchantSettlementService settlementService;
    private final MerchantWithdrawalQueryService withdrawalQueries;

    /** 保留原构造器给既有测试：不带提现队列概览。 */
    public AdminAssistantMerchantQueryService(
            MerchantMapper merchantMapper,
            MerchantWithdrawMapper merchantWithdrawMapper,
            MerchantSettlementRecordMapper settlementRecordMapper,
            MerchantSettlementService settlementService
    ) {
        this(merchantMapper, merchantWithdrawMapper, settlementRecordMapper, settlementService, null);
    }

    @Autowired
    public AdminAssistantMerchantQueryService(
            MerchantMapper merchantMapper,
            MerchantWithdrawMapper merchantWithdrawMapper,
            MerchantSettlementRecordMapper settlementRecordMapper,
            MerchantSettlementService settlementService,
            MerchantWithdrawalQueryService withdrawalQueries
    ) {
        this.merchantMapper = merchantMapper;
        this.merchantWithdrawMapper = merchantWithdrawMapper;
        this.settlementRecordMapper = settlementRecordMapper;
        this.settlementService = settlementService;
        this.withdrawalQueries = withdrawalQueries;
    }

    public AdminAssistantMerchantReviewQueueVO merchantReviewQueue(Integer limit) {
        int safeLimit = requireLimit(limit);
        LocalDateTime queriedAt = LocalDateTime.now();
        long total = zero(merchantMapper.countPendingReview());
        List<Merchant> merchants = merchantMapper.selectAdminAssistantPendingReviewQueue(safeLimit);
        List<AdminAssistantMerchantReviewQueueVO.Item> items = merchants == null ? List.of() : merchants.stream()
                .filter(Objects::nonNull)
                .map(merchant -> new AdminAssistantMerchantReviewQueueVO.Item(
                        merchant.getId(), safeText(merchant.getShopName()), "PENDING_REVIEW", merchant.getCreateTime()
                ))
                .toList();
        LocalDateTime oldest = items.isEmpty() ? null : items.get(0).createdAt();
        return new AdminAssistantMerchantReviewQueueVO(total, oldest, queriedAt, items);
    }

    public AdminAssistantWithdrawQueueVO withdrawQueue(Integer limit) {
        int safeLimit = requireLimit(limit);
        LocalDateTime queriedAt = LocalDateTime.now();
        AdminAssistantWithdrawAggregate aggregate = merchantWithdrawMapper.selectAdminAssistantPendingAggregate();
        AdminAssistantWithdrawAggregate safeAggregate = aggregate == null
                ? new AdminAssistantWithdrawAggregate() : aggregate;
        List<MerchantWithdraw> withdraws = merchantWithdrawMapper.selectAdminAssistantPendingQueue(safeLimit);
        Map<Long, String> merchantNames = merchantNames(withdraws == null ? List.of() : withdraws.stream()
                .map(MerchantWithdraw::getMerchantId).filter(Objects::nonNull).distinct().toList());
        List<AdminAssistantWithdrawQueueVO.Item> items = withdraws == null ? List.of() : withdraws.stream()
                .filter(withdraw -> withdraw != null && withdraw.getId() != null)
                .map(withdraw -> new AdminAssistantWithdrawQueueVO.Item(
                        withdraw.getId(),
                        withdraw.getMerchantId(),
                        safeText(merchantNames.get(withdraw.getMerchantId())),
                        zero(withdraw.getAmount()),
                        WITHDRAW_PENDING,
                        withdraw.getCreateTime()
                ))
                .toList();
        return new AdminAssistantWithdrawQueueVO(
                zero(safeAggregate.getPendingCount()),
                zero(safeAggregate.getPendingAmount()),
                safeAggregate.getOldestApplicationTime(),
                queriedAt,
                items,
                withdrawalQueries!=null && withdrawalQueries.ready()?withdrawalQueries.overview(null):null
        );
    }

    public AdminAssistantSettlementHealthVO settlementHealth(Integer recentLimit) {
        int safeLimit = requireLimit(recentLimit);
        LocalDateTime queriedAt = LocalDateTime.now();
        AdminSettlementSummaryVO summary = settlementService.getAdminSummary();
        AdminSettlementSummaryVO safeSummary = summary == null ? new AdminSettlementSummaryVO() : summary;
        List<MerchantSettlementRecord> recentRecords = settlementRecordMapper.selectAdminAssistantRecentRecords(safeLimit);
        List<MerchantSettlementRecord> safeRecords = recentRecords == null ? List.of() : recentRecords;
        Map<Long, String> merchantNames = merchantNames(safeRecords.stream()
                .map(MerchantSettlementRecord::getMerchantId).filter(Objects::nonNull).distinct().toList());
        List<AdminAssistantSettlementHealthVO.Record> records = safeRecords.stream()
                .filter(record -> record != null && record.getId() != null)
                .map(record -> new AdminAssistantSettlementHealthVO.Record(
                        record.getId(),
                        record.getMerchantId(),
                        safeText(merchantNames.get(record.getMerchantId())),
                        safeText(record.getType()),
                        zero(record.getAmount()),
                        record.getCreateTime()
                ))
                .toList();
        return new AdminAssistantSettlementHealthVO(
                safeSummary.getTotalAvailableBalance(),
                safeSummary.getTotalPendingBalance(),
                safeSummary.getTotalSettledAmount(),
                safeSummary.getTotalWithdrawnAmount(),
                zero(safeSummary.getPendingWithdrawCount()),
                safeSummary.getPendingWithdrawAmount(),
                zero(safeSummary.getApprovedWithdrawCount()),
                safeSummary.getApprovedWithdrawAmount(),
                zero(safeSummary.getRejectedWithdrawCount()),
                safeSummary.getTodaySettlementAmount(),
                safeSummary.getTodayRefundAmount(),
                queriedAt,
                records,
                safeSummary.getWithdrawalOverview()
        );
    }

    private Map<Long, String> merchantNames(List<Long> merchantIds) {
        if (merchantIds.isEmpty()) {
            return Map.of();
        }
        List<Merchant> merchants = merchantMapper.selectBatchIds(merchantIds);
        return merchants == null ? Map.of() : merchants.stream()
                .filter(merchant -> merchant != null && merchant.getId() != null)
                .collect(Collectors.toMap(Merchant::getId, Function.identity(), (left, right) -> left))
                .entrySet().stream()
                .collect(Collectors.toUnmodifiableMap(Map.Entry::getKey, entry -> entry.getValue().getShopName()));
    }

    private int requireLimit(Integer limit) {
        int value = limit == null ? DEFAULT_LIMIT : limit;
        if (value < 1 || value > MAX_LIMIT) {
            throw new BusinessException(400, "查询数量必须在1到10之间");
        }
        return value;
    }

    private String safeText(String value) {
        if (value == null || value.isBlank()) {
            return "";
        }
        String compact = value.replaceAll("[\\r\\n]+", " ").replace('`', '\'').trim();
        return compact.length() <= 100 ? compact : compact.substring(0, 100) + "…";
    }

    private long zero(Long value) {
        return value == null ? 0L : value;
    }

    private BigDecimal zero(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }
}
