package com.foodorder.review.service.impl;

import com.foodorder.common.client.OwnerMerchantPageSupport;
import com.foodorder.common.exception.BusinessException;
import com.foodorder.common.result.Result;
import com.foodorder.review.client.MerchantInternalClient;
import com.foodorder.review.config.MerchantReviewInsightProperties;
import com.foodorder.review.dto.MerchantReviewInsightAggregateDTO;
import com.foodorder.review.dto.MerchantReviewIssue;
import com.foodorder.review.dto.MerchantReviewTopicCountDTO;
import com.foodorder.review.entity.Review;
import com.foodorder.review.mapper.ReviewMapper;
import com.foodorder.review.vo.MerchantReviewInsightsVO;
import com.foodorder.review.vo.MerchantReviewReplyDraftContextVO;
import com.foodorder.review.vo.MerchantReviewSummaryVO;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.LongSupplier;
import java.util.stream.Collectors;

/** 助手查询独立维护归属、整次查询时限和跨批次聚合；只读事务仍由原服务入口管理。 */
final class MerchantReviewAssistantQuery {
    private static final int ASSISTANT_MERCHANT_ID_BATCH_SIZE = 100;
    private static final List<String> ASSISTANT_TOPIC_ORDER = List.of(
            "履约时效", "口味", "包装", "分量", "服务", "其他"
    );
    private static final Set<Integer> ASSISTANT_INSIGHT_DAYS = Set.of(7, 30);

    private final ReviewMapper reviewMapper;
    private final MerchantInternalClient merchantInternalClient;
    private final Clock clock;
    private final long assistantInsightDeadlineNanos;
    private final LongSupplier nanoTime;

    MerchantReviewAssistantQuery(
            ReviewMapper reviewMapper,
            MerchantInternalClient merchantInternalClient,
            Clock clock,
            MerchantReviewInsightProperties insightProperties,
            LongSupplier nanoTime
    ) {
        this.reviewMapper = reviewMapper;
        this.merchantInternalClient = merchantInternalClient;
        this.clock = clock;
        this.assistantInsightDeadlineNanos = insightProperties.deadline().toNanos();
        this.nanoTime = nanoTime == null ? System::nanoTime : nanoTime;
    }

    MerchantReviewInsightsVO getAssistantMerchantInsights(
            Long actorId,
            Long merchantId,
            Integer days,
            MerchantReviewIssue issue,
            Integer limit
    ) {
        long deadlineNanos = insightDeadlineNanos();
        validateAssistantQuery(actorId, days, limit);
        MerchantReviewIssue selectedIssue = issue == null ? MerchantReviewIssue.ALL : issue;
        requireInsightTimeRemaining(deadlineNanos);
        List<Long> merchantIds = resolveOwnedMerchantIds(actorId, merchantId, deadlineNanos);
        requireInsightTimeRemaining(deadlineNanos);
        // 与订单趋势使用同一自然日半开区间，避免跨服务报表多算或漏算边界当天。
        LocalDateTime periodEnd = LocalDate.now(clock).plusDays(1).atStartOfDay();
        LocalDateTime periodStart = periodEnd.minusDays(days);
        MerchantReviewInsightAggregateDTO aggregate = new MerchantReviewInsightAggregateDTO();
        Map<String, Integer> topicCounts = new LinkedHashMap<>();
        List<Review> details = new ArrayList<>();
        for (List<Long> batch : assistantMerchantIdBatches(merchantIds)) {
            requireInsightTimeRemaining(deadlineNanos);
            mergeAssistantAggregate(aggregate, reviewMapper.aggregateAssistantInsights(
                    batch, periodStart, periodEnd
            ));
            requireInsightTimeRemaining(deadlineNanos);
            mergeAssistantTopics(topicCounts, reviewMapper.selectAssistantTopicCounts(
                    batch, periodStart, periodEnd
            ));
            requireInsightTimeRemaining(deadlineNanos);
            List<Review> batchDetails = reviewMapper.selectAssistantInsightDetails(
                    batch, periodStart, periodEnd, selectedIssue.name(), limit
            );
            requireInsightTimeRemaining(deadlineNanos);
            if (batchDetails != null) {
                details.addAll(batchDetails);
            }
        }
        requireInsightTimeRemaining(deadlineNanos);
        details.removeIf(review -> review == null);
        details.sort(Comparator
                .comparingInt(this::assistantDetailPriority)
                .thenComparing(Review::getCreateTime, Comparator.nullsLast(Comparator.reverseOrder()))
                .thenComparing(Review::getId, Comparator.nullsLast(Comparator.reverseOrder())));
        List<MerchantReviewSummaryVO> summaries = details.stream()
                .limit(limit)
                .map(ReviewVoMapper.INSTANCE::toAssistantSummary)
                .toList();
        return new MerchantReviewInsightsVO(
                days,
                periodStart,
                periodEnd,
                safeCount(aggregate.getReviewCount()),
                mergedAverageRating(aggregate),
                safeCount(aggregate.getLowRatingCount()),
                safeCount(aggregate.getPendingReplyCount()),
                toTopicCounts(topicCounts),
                summaries
        );
    }

    MerchantReviewReplyDraftContextVO getAssistantReplyDraftContext(Long actorId, Long merchantId, Long reviewId) {
        validateAssistantActor(actorId);
        if (reviewId == null || reviewId <= 0) {
            throw new BusinessException("reviewId必须为正整数");
        }
        List<Long> merchantIds = resolveOwnedMerchantIds(actorId, merchantId, null);
        Review review = merchantIds.isEmpty()
                ? null
                : reviewMapper.selectAssistantReviewById(reviewId);
        if (review != null && (review.getMerchantId() == null || !merchantIds.contains(review.getMerchantId()))) {
            review = null;
        }
        if (review == null) {
            throw new BusinessException(404, "评价不存在或无权查看");
        }
        return ReviewVoMapper.INSTANCE.toReplyDraftContext(review);
    }

    private long insightDeadlineNanos() {
        return nanoTime.getAsLong() + assistantInsightDeadlineNanos;
    }

    private void requireInsightTimeRemaining(long deadlineNanos) {
        if (deadlineNanos - nanoTime.getAsLong() <= 0) {
            throw new BusinessException(503, "评价洞察查询超时，请稍后重试");
        }
    }

    private void validateAssistantQuery(Long actorId, Integer days, Integer limit) {
        validateAssistantActor(actorId);
        if (days == null || !ASSISTANT_INSIGHT_DAYS.contains(days)) {
            throw new BusinessException("days仅支持7或30");
        }
        if (limit == null || limit < 1 || limit > 10) {
            throw new BusinessException("limit必须在1到10之间");
        }
    }

    private void validateAssistantActor(Long actorId) {
        if (actorId == null || actorId <= 0) {
            throw new BusinessException(401, "商家身份无效或已过期");
        }
    }

    private List<Long> resolveOwnedMerchantIds(Long actorId, Long merchantId, Long deadlineNanos) {
        if (merchantId != null && merchantId <= 0) {
            throw new BusinessException("merchantId必须为正整数");
        }
        Result<List<Long>> result;
        try {
            result = deadlineNanos == null
                    ? merchantInternalClient.activeMerchantIds(actorId)
                    : OwnerMerchantPageSupport.collectUntil(
                            (afterId, limit) -> merchantInternalClient.activeMerchantIdsPage(
                                    actorId, afterId, limit
                            ),
                            nanoTime,
                            deadlineNanos
                    );
        } catch (RuntimeException e) {
            throw new BusinessException(503, "店铺服务暂时不可用，请稍后重试");
        }
        if (deadlineNanos != null) {
            requireInsightTimeRemaining(deadlineNanos);
        }
        if (result != null && result.getCode() == 413) {
            throw BusinessException.fromResult(result, "名下门店数量超过分页收集上限");
        }
        if (result == null || result.getCode() != 200 || result.getData() == null) {
            throw new BusinessException(503, "店铺服务暂时不可用，请稍后重试");
        }
        List<Long> ownedMerchantIds = result.getData().stream()
                .filter(id -> id != null && id > 0)
                .distinct()
                .toList();
        if (merchantId == null) {
            return ownedMerchantIds;
        }
        if (!ownedMerchantIds.contains(merchantId)) {
            throw new BusinessException(403, "无权查看该门店评价");
        }
        return List.of(merchantId);
    }

    private int safeCount(Integer value) {
        return value == null ? 0 : value;
    }

    private BigDecimal safeAverageRating(BigDecimal value) {
        return (value == null ? BigDecimal.ZERO : value).setScale(2, RoundingMode.HALF_UP);
    }

    private void mergeAssistantAggregate(
            MerchantReviewInsightAggregateDTO target,
            MerchantReviewInsightAggregateDTO source
    ) {
        if (source == null) {
            return;
        }
        int sourceReviewCount = safeCount(source.getReviewCount());
        target.setReviewCount(safeCount(target.getReviewCount()) + sourceReviewCount);
        target.setLowRatingCount(safeCount(target.getLowRatingCount()) + safeCount(source.getLowRatingCount()));
        target.setPendingReplyCount(
                safeCount(target.getPendingReplyCount()) + safeCount(source.getPendingReplyCount())
        );
        BigDecimal sourceRatingSum = source.getRatingSum();
        if (sourceRatingSum == null) {
            sourceRatingSum = safeDecimal(source.getAverageRating())
                    .multiply(BigDecimal.valueOf(sourceReviewCount));
        }
        target.setRatingSum(safeDecimal(target.getRatingSum()).add(sourceRatingSum));
    }

    private void mergeAssistantTopics(
            Map<String, Integer> target,
            List<MerchantReviewTopicCountDTO> source
    ) {
        if (source == null) {
            return;
        }
        for (MerchantReviewTopicCountDTO topic : source) {
            if (topic == null || !StringUtils.hasText(topic.getTopic())) {
                continue;
            }
            target.merge(topic.getTopic().trim(), safeCount(topic.getTopicCount()), Integer::sum);
        }
    }

    private BigDecimal mergedAverageRating(MerchantReviewInsightAggregateDTO aggregate) {
        int reviewCount = safeCount(aggregate.getReviewCount());
        if (reviewCount <= 0) {
            return safeAverageRating(aggregate.getAverageRating());
        }
        return safeDecimal(aggregate.getRatingSum())
                .divide(BigDecimal.valueOf(reviewCount), 2, RoundingMode.HALF_UP);
    }

    private Map<String, Integer> toTopicCounts(Map<String, Integer> topicCounts) {
        if (topicCounts == null || topicCounts.isEmpty()) {
            return Map.of();
        }
        return topicCounts.entrySet().stream()
                .sorted((left, right) -> {
                    int count = Integer.compare(right.getValue(), left.getValue());
                    if (count != 0) {
                        return count;
                    }
                    return Integer.compare(topicOrder(left.getKey()), topicOrder(right.getKey()));
                })
                .collect(Collectors.toMap(
                        Map.Entry::getKey,
                        Map.Entry::getValue,
                        (left, right) -> left,
                        LinkedHashMap::new
                ));
    }

    private int topicOrder(String topic) {
        int index = ASSISTANT_TOPIC_ORDER.indexOf(topic);
        return index < 0 ? Integer.MAX_VALUE : index;
    }

    private int assistantDetailPriority(Review review) {
        return review != null
                && review.getRating() != null
                && review.getRating() >= 1
                && review.getRating() <= 3
                && !StringUtils.hasText(review.getMerchantReply())
                ? 0 : 1;
    }

    private BigDecimal safeDecimal(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }

    private List<List<Long>> assistantMerchantIdBatches(List<Long> merchantIds) {
        List<List<Long>> batches = new ArrayList<>();
        for (int start = 0; start < merchantIds.size(); start += ASSISTANT_MERCHANT_ID_BATCH_SIZE) {
            batches.add(merchantIds.subList(
                    start, Math.min(start + ASSISTANT_MERCHANT_ID_BATCH_SIZE, merchantIds.size())
            ));
        }
        return batches;
    }
}
