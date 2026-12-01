package com.foodorder.review.service;

import com.foodorder.common.exception.BusinessException;
import com.foodorder.review.dto.AdminAssistantReviewAggregateDTO;
import com.foodorder.review.entity.Review;
import com.foodorder.review.mapper.ReviewMapper;
import com.foodorder.review.vo.AdminAssistantReviewModerationQueueVO;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.regex.Pattern;

@Service
public class AdminAssistantReviewQueryService {
    private static final int MAX_LIMIT = 10;
    private static final int TEXT_LIMIT = 160;
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Shanghai");
    private static final Pattern EMAIL = Pattern.compile(
            "(?i)(?<![a-z0-9._%+-])[a-z0-9._%+-]+@[a-z0-9.-]+\\.[a-z]{2,}(?![a-z0-9._%+-])"
    );
    private static final Pattern ID_CARD = Pattern.compile(
            "(?<![0-9A-Za-z])(?:\\d{17}[0-9Xx]|\\d{15})(?![0-9A-Za-z])"
    );
    private static final Pattern MOBILE = Pattern.compile("(?<!\\d)1[3-9]\\d{9}(?!\\d)");
    private static final Pattern ROLE_PREFIX = Pattern.compile(
            "(?i)\\b(system|assistant|developer|tool|user)\\s*:"
    );

    private final ReviewMapper reviewMapper;
    private final Clock clock;

    @Autowired
    public AdminAssistantReviewQueryService(ReviewMapper reviewMapper) {
        this(reviewMapper, Clock.system(BUSINESS_ZONE));
    }

    AdminAssistantReviewQueryService(ReviewMapper reviewMapper, Clock clock) {
        this.reviewMapper = reviewMapper;
        this.clock = clock == null ? Clock.system(BUSINESS_ZONE) : clock;
    }

    @Transactional(readOnly = true)
    public AdminAssistantReviewModerationQueueVO moderationQueue(Integer requestedLimit) {
        int limit = normalizeLimit(requestedLimit);
        LocalDateTime queriedAt = LocalDateTime.now(clock);
        LocalDateTime periodEnd = LocalDate.now(clock).plusDays(1).atStartOfDay();
        LocalDateTime periodStart = periodEnd.minusDays(30);
        AdminAssistantReviewAggregateDTO aggregate = reviewMapper.aggregateAdminAssistantModerationQueue(
                periodStart, periodEnd
        );
        AdminAssistantReviewAggregateDTO safeAggregate = aggregate == null
                ? new AdminAssistantReviewAggregateDTO() : aggregate;
        List<Review> reviews = reviewMapper.selectAdminAssistantModerationQueue(
                periodStart, periodEnd, limit
        );
        List<AdminAssistantReviewModerationQueueVO.Item> items = reviews == null ? List.of() : reviews.stream()
                .filter(review -> review != null && review.getId() != null)
                .limit(limit)
                .map(this::toItem)
                .toList();
        return new AdminAssistantReviewModerationQueueVO(
                zero(safeAggregate.getLowRatingCount()),
                zero(safeAggregate.getPendingReplyCount()),
                periodStart,
                periodEnd,
                queriedAt,
                items
        );
    }

    private AdminAssistantReviewModerationQueueVO.Item toItem(Review review) {
        boolean lowRating = review.getRating() != null && review.getRating() >= 1 && review.getRating() <= 3;
        boolean pendingReply = !StringUtils.hasText(review.getMerchantReply());
        String attentionType = lowRating && pendingReply
                ? "LOW_RATING_PENDING_REPLY"
                : lowRating ? "LOW_RATING" : "PENDING_REPLY";
        return new AdminAssistantReviewModerationQueueVO.Item(
                review.getId(),
                review.getMerchantId(),
                review.getRating(),
                redact(review.getContent()),
                pendingReply ? "PENDING" : "REPLIED",
                review.getCreateTime(),
                attentionType
        );
    }

    private int normalizeLimit(Integer limit) {
        int normalized = limit == null ? MAX_LIMIT : limit;
        if (normalized < 1 || normalized > MAX_LIMIT) {
            throw new BusinessException(400, "查询数量必须在1到10之间");
        }
        return normalized;
    }

    private String redact(String value) {
        if (!StringUtils.hasText(value)) {
            return null;
        }
        String redacted = ID_CARD.matcher(value).replaceAll("[身份证已隐藏]");
        redacted = MOBILE.matcher(redacted).replaceAll("[手机号已隐藏]");
        redacted = EMAIL.matcher(redacted).replaceAll("[邮箱已隐藏]");
        redacted = ROLE_PREFIX.matcher(redacted).replaceAll("$1：");
        String compact = redacted.replaceAll("[\\p{Cntrl}\\r\\n\\t]+", " ")
                .replace('`', '\'')
                .trim();
        return compact.length() <= TEXT_LIMIT
                ? compact
                : compact.substring(0, TEXT_LIMIT - 1) + "…";
    }

    private long zero(Long value) {
        return value == null ? 0L : value;
    }
}
