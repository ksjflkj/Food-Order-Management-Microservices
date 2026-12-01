package com.foodorder.review.service.impl;

import com.foodorder.review.client.dto.UserSummaryDTO;
import com.foodorder.review.entity.Review;
import com.foodorder.review.vo.MerchantReviewReplyDraftContextVO;
import com.foodorder.review.vo.MerchantReviewSummaryVO;
import com.foodorder.review.vo.ReviewVO;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.Named;
import org.mapstruct.ReportingPolicy;
import org.mapstruct.factory.Mappers;
import org.springframework.util.StringUtils;

import java.util.regex.Pattern;

/** 普通评价保留原文；助手只能取得脱敏的受限 VO，新增目标字段必须在编译期复核。 */
@Mapper(unmappedTargetPolicy = ReportingPolicy.ERROR)
abstract class ReviewVoMapper {
    static final ReviewVoMapper INSTANCE = Mappers.getMapper(ReviewVoMapper.class);

    private static final int ASSISTANT_TEXT_LIMIT = 300;
    private static final Pattern ASSISTANT_EMAIL_PATTERN = Pattern.compile(
            "(?i)(?<![a-z0-9._%+-])[a-z0-9._%+-]+@[a-z0-9.-]+\\.[a-z]{2,}(?![a-z0-9._%+-])"
    );
    private static final Pattern ASSISTANT_ID_CARD_PATTERN = Pattern.compile(
            "(?<![0-9A-Za-z])(?:\\d{17}[0-9Xx]|\\d{15})(?![0-9A-Za-z])"
    );
    private static final Pattern ASSISTANT_MOBILE_PATTERN = Pattern.compile(
            "(?<!\\d)1[3-9]\\d{9}(?!\\d)"
    );

    @Mapping(target = "id", source = "review.id")
    @Mapping(target = "shopName", source = "shopName")
    @Mapping(target = "nickname", expression = "java(displayName(user, review.getUserId()))")
    @Mapping(target = "avatar", source = "user.avatar")
    abstract ReviewVO toVO(Review review, String shopName, UserSummaryDTO user);

    @Mapping(target = "reviewId", source = "id")
    @Mapping(target = "content", source = "content", qualifiedByName = "redactAssistantText")
    @Mapping(target = "followUpContent", source = "followUpContent", qualifiedByName = "redactAssistantText")
    @Mapping(target = "replyStatus", expression = "java(replyStatus(review))")
    abstract MerchantReviewSummaryVO toAssistantSummary(Review review);

    @Mapping(target = "reviewId", source = "id")
    @Mapping(target = "content", source = "content", qualifiedByName = "redactAssistantText")
    @Mapping(target = "followUpContent", source = "followUpContent", qualifiedByName = "redactAssistantText")
    @Mapping(target = "replyStatus", expression = "java(replyStatus(review))")
    abstract MerchantReviewReplyDraftContextVO toReplyDraftContext(Review review);

    static String displayName(UserSummaryDTO user, Long userId) {
        if (user == null) {
            return "用户#" + userId;
        }
        if (StringUtils.hasText(user.getNickname())) {
            return user.getNickname();
        }
        if (StringUtils.hasText(user.getUsername())) {
            return user.getUsername();
        }
        return "用户#" + userId;
    }

    static String replyStatus(Review review) {
        return StringUtils.hasText(review.getMerchantReply()) ? "REPLIED" : "PENDING";
    }

    @Named("redactAssistantText")
    static String redactAssistantText(String value) {
        if (!StringUtils.hasText(value)) {
            return null;
        }
        // 先脱敏后截断，避免边界处只剩半个号码而逃过匹配。
        String redacted = ASSISTANT_ID_CARD_PATTERN.matcher(value).replaceAll("[身份证已隐藏]");
        redacted = ASSISTANT_MOBILE_PATTERN.matcher(redacted).replaceAll("[手机号已隐藏]");
        redacted = ASSISTANT_EMAIL_PATTERN.matcher(redacted).replaceAll("[邮箱已隐藏]");
        String compact = redacted.replaceAll("[\\r\\n]+", " ")
                .replace('`', '\'')
                .trim();
        return compact.length() <= ASSISTANT_TEXT_LIMIT
                ? compact
                : compact.substring(0, ASSISTANT_TEXT_LIMIT - 1) + "…";
    }
}
