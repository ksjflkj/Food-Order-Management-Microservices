package com.foodorder.seckill.service;

import com.foodorder.common.exception.BusinessException;
import com.foodorder.seckill.constant.SeckillStatus;
import com.foodorder.seckill.constant.SeckillWarmupStatus;
import com.foodorder.seckill.entity.SeckillActivity;
import com.foodorder.seckill.mapper.SeckillActivityMapper;
import com.foodorder.seckill.vo.AdminAssistantSeckillReviewQueueVO;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;

/** Read-only source for the administrator assistant. No review or lifecycle command is exposed. */
@Service
public class AdminAssistantSeckillQueryService {
    private static final int MAX_LIMIT = 10;
    private final SeckillActivityMapper activityMapper;
    private final Clock clock;

    @Autowired
    public AdminAssistantSeckillQueryService(SeckillActivityMapper activityMapper) {
        this(activityMapper, Clock.systemDefaultZone());
    }

    AdminAssistantSeckillQueryService(SeckillActivityMapper activityMapper, Clock clock) {
        this.activityMapper = activityMapper;
        this.clock = clock == null ? Clock.systemDefaultZone() : clock;
    }

    @Transactional(readOnly = true)
    public AdminAssistantSeckillReviewQueueVO reviewQueue(Integer requestedLimit) {
        int limit = normalizeLimit(requestedLimit);
        LocalDateTime queriedAt = LocalDateTime.now(clock);
        long pendingReviewCount = activityMapper.countAdminAssistantPendingReview();
        long operationalAlertCount = activityMapper.countAdminAssistantOperationalAlerts();
        List<SeckillActivity> activities = activityMapper.selectAdminAssistantReviewQueue(limit);
        List<AdminAssistantSeckillReviewQueueVO.Item> items = activities == null ? List.of() : activities.stream()
                .filter(activity -> activity != null && activity.getId() != null)
                .limit(limit)
                .map(this::toItem)
                .toList();
        return new AdminAssistantSeckillReviewQueueVO(
                Math.max(0L, pendingReviewCount),
                Math.max(0L, operationalAlertCount),
                queriedAt,
                items
        );
    }

    private AdminAssistantSeckillReviewQueueVO.Item toItem(SeckillActivity activity) {
        String attentionType;
        String summary;
        if (SeckillStatus.ACTIVITY_PENDING_REVIEW.equals(activity.getStatus())) {
            attentionType = "PENDING_REVIEW";
            summary = "活动待管理员审核";
        } else if (SeckillWarmupStatus.MANUAL_REQUIRED.equals(activity.getWarmupStatus())) {
            attentionType = "WARMUP_MANUAL_REQUIRED";
            summary = "库存预热重试已耗尽，需人工核验";
        } else if (SeckillWarmupStatus.FAILED.equals(activity.getWarmupStatus())) {
            attentionType = "WARMUP_FAILED";
            summary = "库存预热失败，需人工核验";
        } else if ("FAILED".equals(activity.getStockReservationStatus())) {
            attentionType = "STOCK_RESERVATION_FAILED";
            summary = "商品库存预占失败，需人工核验";
        } else {
            attentionType = "OPERATION_ALERT";
            summary = "秒杀活动存在运营告警";
        }
        return new AdminAssistantSeckillReviewQueueVO.Item(
                activity.getId(), activity.getMerchantId(), safeText(activity.getTitle()),
                safeText(activity.getStatus()), activity.getStartTime(), attentionType, summary
        );
    }

    private int normalizeLimit(Integer limit) {
        int normalized = limit == null ? MAX_LIMIT : limit;
        if (normalized < 1 || normalized > MAX_LIMIT) {
            throw new BusinessException(400, "查询数量必须在1到10之间");
        }
        return normalized;
    }

    private String safeText(String value) {
        if (value == null || value.isBlank()) return "无";
        String compact = value.replaceAll("[\\r\\n\\t]+", " ")
                .replace('`', '\'').trim();
        return compact.length() <= 160 ? compact : compact.substring(0, 159) + "…";
    }
}
