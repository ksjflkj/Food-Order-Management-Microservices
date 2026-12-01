package com.foodorder.marketing.service.impl;

import com.foodorder.common.exception.BusinessException;
import com.foodorder.common.result.Result;
import com.foodorder.marketing.client.MerchantInternalClient;
import com.foodorder.marketing.mapper.ActivityMapper;
import com.foodorder.marketing.mapper.CouponMapper;
import com.foodorder.marketing.mapper.projection.MerchantMarketingHealthAggregate;
import com.foodorder.marketing.mapper.projection.MerchantMarketingHealthItem;
import com.foodorder.marketing.service.MerchantMarketingHealthService;
import com.foodorder.marketing.vo.MerchantMarketingHealthVO;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Set;

@Service
public class MerchantMarketingHealthServiceImpl implements MerchantMarketingHealthService {
    private static final String STATUS_ACTIVE = "ACTIVE";
    private static final String RUNTIME_RUNNING = "RUNNING";
    private static final String RUNTIME_SCHEDULED = "SCHEDULED";
    private static final String RUNTIME_ENDED = "ENDED";
    private static final String RUNTIME_DISABLED = "DISABLED";
    private static final int DEFAULT_LIMIT = 10;
    private static final int MAX_LIMIT = 10;
    private static final int EXPIRING_DAYS = 7;
    private static final String ISSUE_EXHAUSTED = "EXHAUSTED";
    private static final String ISSUE_ENDING_SOON = "ENDING_SOON";
    private static final Set<String> SUPPORTED_ISSUES = Set.of(
            ISSUE_EXHAUSTED, ISSUE_ENDING_SOON,
            RUNTIME_SCHEDULED, RUNTIME_ENDED, RUNTIME_DISABLED
    );

    private final CouponMapper couponMapper;
    private final ActivityMapper activityMapper;
    private final MerchantInternalClient merchantInternalClient;
    private final Clock clock;

    public MerchantMarketingHealthServiceImpl(
            CouponMapper couponMapper,
            ActivityMapper activityMapper,
            MerchantInternalClient merchantInternalClient,
            Clock clock
    ) {
        this.couponMapper = couponMapper;
        this.activityMapper = activityMapper;
        this.merchantInternalClient = merchantInternalClient;
        this.clock = clock;
    }

    @Override
    public MerchantMarketingHealthVO getHealth(Long actorId, Long merchantId, String issue, Integer limit) {
        if (actorId == null) {
            throw new BusinessException("用户未登录");
        }
        String normalizedIssue = normalizeIssue(issue);
        int normalizedLimit = normalizeLimit(limit);
        List<Long> ownedMerchantIds = ownedMerchantIds(actorId);
        List<Long> targetMerchantIds = targetMerchantIds(ownedMerchantIds, merchantId);
        if (targetMerchantIds.isEmpty()) {
            return emptyHealth();
        }

        LocalDateTime now = LocalDateTime.now(clock);
        LocalDateTime expiringDeadline = now.plusDays(EXPIRING_DAYS);
        MerchantMarketingHealthAggregate couponAggregate = couponMapper.aggregateMerchantMarketingHealth(
                targetMerchantIds, now, expiringDeadline);
        MerchantMarketingHealthAggregate activityAggregate = activityMapper.aggregateMerchantMarketingHealth(
                targetMerchantIds, now, expiringDeadline);
        long running = aggregateCount(couponAggregate, MerchantMarketingHealthAggregate::getRunning)
                + aggregateCount(activityAggregate, MerchantMarketingHealthAggregate::getRunning);
        long scheduled = aggregateCount(couponAggregate, MerchantMarketingHealthAggregate::getScheduled)
                + aggregateCount(activityAggregate, MerchantMarketingHealthAggregate::getScheduled);
        long ended = aggregateCount(couponAggregate, MerchantMarketingHealthAggregate::getEnded)
                + aggregateCount(activityAggregate, MerchantMarketingHealthAggregate::getEnded);
        long disabled = aggregateCount(couponAggregate, MerchantMarketingHealthAggregate::getDisabled)
                + aggregateCount(activityAggregate, MerchantMarketingHealthAggregate::getDisabled);
        long exhausted = aggregateCount(couponAggregate, MerchantMarketingHealthAggregate::getExhausted)
                + aggregateCount(activityAggregate, MerchantMarketingHealthAggregate::getExhausted);
        long expiringSoon = aggregateCount(couponAggregate, MerchantMarketingHealthAggregate::getExpiringSoon)
                + aggregateCount(activityAggregate, MerchantMarketingHealthAggregate::getExpiringSoon);

        List<Promotion> promotions = new ArrayList<>();
        List<MerchantMarketingHealthItem> queriedCoupons = couponMapper.selectMerchantMarketingHealthItems(
                targetMerchantIds, normalizedIssue, now, expiringDeadline, normalizedLimit);
        if (queriedCoupons != null) {
            queriedCoupons.stream()
                    .filter(item -> targetMerchantIds.contains(item.getMerchantId()))
                    .map(item -> toPromotion(item, "COUPON", now, expiringDeadline))
                    .forEach(promotions::add);
        }
        List<MerchantMarketingHealthItem> queriedActivities = activityMapper.selectMerchantMarketingHealthItems(
                targetMerchantIds, normalizedIssue, now, expiringDeadline, normalizedLimit);
        if (queriedActivities != null) {
            queriedActivities.stream()
                    .filter(item -> targetMerchantIds.contains(item.getMerchantId()))
                    .map(item -> toPromotion(item, "ACTIVITY", now, expiringDeadline))
                    .forEach(promotions::add);
        }

        List<MerchantMarketingHealthVO.Item> items = promotions.stream()
                .filter(promotion -> matchesIssue(promotion, normalizedIssue))
                .sorted(Comparator
                        .comparingInt(this::severity)
                        .thenComparing(Promotion::endTime, Comparator.nullsLast(Comparator.naturalOrder()))
                        .thenComparing(Promotion::id, Comparator.nullsLast(Comparator.naturalOrder())))
                .limit(normalizedLimit)
                .map(this::toItem)
                .toList();

        return new MerchantMarketingHealthVO(
                running, scheduled, ended, disabled, exhausted, expiringSoon, items
        );
    }

    private List<Long> ownedMerchantIds(Long actorId) {
        Result<List<Long>> result = merchantInternalClient.listActiveMerchantIds(actorId);
        if (result == null) {
            throw new BusinessException(503, "门店查询暂时不可用");
        }
        if (result.getCode() != 200) {
            throw new BusinessException(result.getCode(), result.getMessage());
        }
        if (result.getData() == null) {
            throw new BusinessException(503, "门店查询暂时不可用");
        }
        List<Long> ids = result.getData();
        return ids.stream()
                .filter(Objects::nonNull)
                .filter(id -> id > 0)
                .distinct()
                .toList();
    }

    private List<Long> targetMerchantIds(List<Long> ownedMerchantIds, Long merchantId) {
        if (merchantId == null) {
            return ownedMerchantIds;
        }
        if (merchantId <= 0 || !ownedMerchantIds.contains(merchantId)) {
            throw new BusinessException(403, "无权查看该门店");
        }
        return List.of(merchantId);
    }

    private Promotion toPromotion(
            MerchantMarketingHealthItem item,
            String type,
            LocalDateTime now,
            LocalDateTime expiringDeadline
    ) {
        String runtimeStatus = runtimeStatus(item.getStatus(), item.getStartTime(), item.getEndTime(), now);
        return new Promotion(
                type,
                item.getId(),
                item.getMerchantId(),
                item.getName(),
                runtimeStatus,
                "COUPON".equals(type) && item.getRemainCount() != null && item.getRemainCount() <= 0,
                isExpiringSoon(runtimeStatus, item.getEndTime(), now, expiringDeadline),
                item.getRemainCount(),
                item.getStartTime(),
                item.getEndTime()
        );
    }

    private String runtimeStatus(
            String status,
            LocalDateTime startTime,
            LocalDateTime endTime,
            LocalDateTime now
    ) {
        if (!STATUS_ACTIVE.equals(status)) {
            return RUNTIME_DISABLED;
        }
        if (startTime != null && now.isBefore(startTime)) {
            return RUNTIME_SCHEDULED;
        }
        if (endTime != null && now.isAfter(endTime)) {
            return RUNTIME_ENDED;
        }
        return RUNTIME_RUNNING;
    }

    private boolean isExpiringSoon(
            String runtimeStatus,
            LocalDateTime endTime,
            LocalDateTime now,
            LocalDateTime deadline
    ) {
        if (endTime == null || RUNTIME_DISABLED.equals(runtimeStatus) || RUNTIME_ENDED.equals(runtimeStatus)) {
            return false;
        }
        return !endTime.isBefore(now) && !endTime.isAfter(deadline);
    }

    private long aggregateCount(
            MerchantMarketingHealthAggregate aggregate,
            java.util.function.Function<MerchantMarketingHealthAggregate, Long> getter
    ) {
        if (aggregate == null) {
            return 0L;
        }
        Long value = getter.apply(aggregate);
        return value == null ? 0L : value;
    }

    private int severity(Promotion promotion) {
        if (promotion.exhausted()) {
            return 0;
        }
        if (promotion.expiringSoon()) {
            return 1;
        }
        return switch (promotion.runtimeStatus()) {
            case RUNTIME_DISABLED -> 2;
            case RUNTIME_ENDED -> 3;
            case RUNTIME_SCHEDULED -> 4;
            default -> 5;
        };
    }

    private MerchantMarketingHealthVO.Item toItem(Promotion promotion) {
        return new MerchantMarketingHealthVO.Item(
                promotion.type(),
                promotion.id(),
                promotion.merchantId(),
                promotion.name(),
                promotion.runtimeStatus(),
                promotion.exhausted(),
                promotion.expiringSoon(),
                promotion.remainCount(),
                promotion.startTime(),
                promotion.endTime()
        );
    }

    private int normalizeLimit(Integer limit) {
        if (limit == null) {
            return DEFAULT_LIMIT;
        }
        if (limit < 1 || limit > MAX_LIMIT) {
            throw new BusinessException(400, "营销明细数量必须在1到10之间");
        }
        return limit;
    }

    private String normalizeIssue(String issue) {
        if (issue == null || issue.isBlank()) {
            return null;
        }
        String normalized = issue.trim();
        if (!SUPPORTED_ISSUES.contains(normalized)) {
            throw new BusinessException("不支持的营销问题类型");
        }
        return normalized;
    }

    private boolean matchesIssue(Promotion promotion, String issue) {
        if (issue == null) {
            return true;
        }
        return switch (issue) {
            case ISSUE_EXHAUSTED -> promotion.exhausted();
            case ISSUE_ENDING_SOON -> promotion.expiringSoon();
            default -> issue.equals(promotion.runtimeStatus());
        };
    }

    private MerchantMarketingHealthVO emptyHealth() {
        return new MerchantMarketingHealthVO(0, 0, 0, 0, 0, 0, List.of());
    }

    private record Promotion(
            String type,
            Long id,
            Long merchantId,
            String name,
            String runtimeStatus,
            boolean exhausted,
            boolean expiringSoon,
            Integer remainCount,
            LocalDateTime startTime,
            LocalDateTime endTime
    ) {
    }
}
