package com.foodorder.marketing.service.impl;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.foodorder.common.exception.BusinessException;
import com.foodorder.marketing.entity.Activity;
import com.foodorder.marketing.entity.Coupon;
import com.foodorder.marketing.mapper.ActivityMapper;
import com.foodorder.marketing.mapper.CouponMapper;
import com.foodorder.marketing.mapper.projection.MerchantPromotionCount;
import com.foodorder.marketing.vo.MerchantPromotionSummaryVO;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static com.foodorder.marketing.service.CouponService.MAX_PROMOTION_SUMMARY_MERCHANTS;

/** 促销摘要跨优惠券与活动聚合，但不参与领取、核销和退回事务。 */
final class MerchantPromotionQuery {
    private static final TypeReference<List<Map<String, Object>>> ACTIVITY_RULES_TYPE = new TypeReference<>() {
    };
    private static final String COUPON_TYPE_DISCOUNT = "DISCOUNT";
    private static final int PROMOTION_TAG_LIMIT = 2;

    private final CouponMapper couponMapper;
    private final ActivityMapper activityMapper;
    private final ObjectMapper objectMapper;

    MerchantPromotionQuery(CouponMapper couponMapper, ActivityMapper activityMapper, ObjectMapper objectMapper) {
        this.couponMapper = couponMapper;
        this.activityMapper = activityMapper;
        this.objectMapper = objectMapper;
    }

    Map<Long, MerchantPromotionSummaryVO> summarizeMerchantPromotions(List<Long> merchantIds) {
        if (merchantIds == null || merchantIds.isEmpty()) {
            return Collections.emptyMap();
        }
        if (merchantIds.size() > MAX_PROMOTION_SUMMARY_MERCHANTS) {
            throw new BusinessException("商家ID数量不能超过" + MAX_PROMOTION_SUMMARY_MERCHANTS);
        }
        List<Long> safeMerchantIds = merchantIds.stream()
                .filter(id -> id != null && id > 0)
                .distinct()
                .toList();
        if (safeMerchantIds.isEmpty()) {
            return Collections.emptyMap();
        }
        LocalDateTime now = LocalDateTime.now();
        Map<Long, MerchantPromotionSummaryVO> summaries = safeMerchantIds.stream()
                .collect(Collectors.toMap(id -> id, id -> new MerchantPromotionSummaryVO(id, new ArrayList<>(), 0, 0)));

        applyPromotionCounts(summaries, couponMapper.countActiveMerchantPromotions(safeMerchantIds, now), true);
        List<Coupon> coupons = nullToEmpty(
                couponMapper.selectActiveMerchantPromotionTags(safeMerchantIds, now, PROMOTION_TAG_LIMIT));
        for (Coupon coupon : coupons) {
            MerchantPromotionSummaryVO summary = summaries.get(coupon.getMerchantId());
            if (summary == null) {
                continue;
            }
            if (summary.getTags().size() < PROMOTION_TAG_LIMIT) {
                summary.getTags().add(formatCouponTag(coupon));
            }
        }

        List<MerchantPromotionCount> activityCounts = activityMapper == null
                ? List.of()
                : activityMapper.countActiveMerchantPromotions(safeMerchantIds, now);
        applyPromotionCounts(summaries, activityCounts, false);
        List<Activity> activities = activityMapper == null
                ? List.of()
                : nullToEmpty(activityMapper.selectActiveMerchantPromotionTags(
                        safeMerchantIds, now, PROMOTION_TAG_LIMIT));
        for (Activity activity : activities) {
            MerchantPromotionSummaryVO summary = summaries.get(activity.getMerchantId());
            if (summary == null) {
                continue;
            }
            if (summary.getTags().size() < PROMOTION_TAG_LIMIT) {
                summary.getTags().add(formatActivityTag(activity.getRules()));
            }
        }
        return summaries;
    }

    private void applyPromotionCounts(
            Map<Long, MerchantPromotionSummaryVO> summaries,
            List<MerchantPromotionCount> queriedCounts,
            boolean coupon
    ) {
        for (MerchantPromotionCount count : nullToEmpty(queriedCounts)) {
            if (count == null || count.getMerchantId() == null || count.getPromotionCount() == null) {
                continue;
            }
            MerchantPromotionSummaryVO summary = summaries.get(count.getMerchantId());
            if (summary == null) {
                continue;
            }
            int promotionCount = Math.toIntExact(count.getPromotionCount());
            if (coupon) {
                summary.setCouponCount(promotionCount);
            } else {
                summary.setActivityCount(promotionCount);
            }
        }
    }

    private <T> List<T> nullToEmpty(List<T> values) {
        return values == null ? List.of() : values;
    }

    private String formatCouponTag(Coupon coupon) {
        if (COUPON_TYPE_DISCOUNT.equals(coupon.getType())) {
            // 这里的 divide(TEN) 是纯展示且除数为 10，商必然有限，不会抛异常，故保持原样。
            return stripTrailingZeros(coupon.getValue().divide(BigDecimal.TEN)) + "折券";
        }
        BigDecimal minAmount = coupon.getMinAmount() == null ? BigDecimal.ZERO : coupon.getMinAmount();
        String reduceAmount = stripTrailingZeros(coupon.getValue());
        if (minAmount.compareTo(BigDecimal.ZERO) > 0) {
            return "满" + stripTrailingZeros(minAmount) + "减" + reduceAmount;
        }
        return "无门槛减" + reduceAmount;
    }

    private String formatActivityTag(String rules) {
        if (!StringUtils.hasText(rules)) {
            return "满减优惠";
        }
        try {
            List<Map<String, Object>> parsed = objectMapper.readValue(rules, ACTIVITY_RULES_TYPE);
            if (parsed == null || parsed.isEmpty()) {
                return "满减优惠";
            }
            Map<String, Object> rule = parsed.get(0);
            Object threshold = rule == null ? null : rule.get("threshold");
            Object reduce = rule == null ? null : rule.get("reduce");
            if (threshold == null || reduce == null) {
                return "满减优惠";
            }
            return "满" + stripTrailingZeros(new BigDecimal(threshold.toString()))
                    + "减" + stripTrailingZeros(new BigDecimal(reduce.toString()));
        } catch (JsonProcessingException | NumberFormatException e) {
            return "满减优惠";
        }
    }

    private String stripTrailingZeros(BigDecimal value) {
        if (value == null) {
            return "0";
        }
        return value.stripTrailingZeros().toPlainString();
    }
}
