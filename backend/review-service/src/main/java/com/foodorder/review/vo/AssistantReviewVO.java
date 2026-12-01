package com.foodorder.review.vo;

import java.time.LocalDateTime;
import java.util.regex.Pattern;

public record AssistantReviewVO(
        Long id,
        Long merchantId,
        String merchantName,
        Integer rating,
        String content,
        String merchantReply,
        String followUpContent,
        LocalDateTime createTime
) {
    private static final Pattern EMAIL_PATTERN = Pattern.compile(
            "(?i)(?<![a-z0-9._%+-])[a-z0-9._%+-]+@[a-z0-9.-]+\\.[a-z]{2,}(?![a-z0-9._%+-])"
    );
    private static final Pattern ID_CARD_PATTERN = Pattern.compile(
            "(?<![0-9A-Za-z])(?:\\d{17}[0-9Xx]|\\d{15})(?![0-9A-Za-z])"
    );
    private static final Pattern MOBILE_PATTERN = Pattern.compile("(?<!\\d)1[3-9]\\d{9}(?!\\d)");

    public static AssistantReviewVO from(ReviewVO review) {
        return new AssistantReviewVO(
                review.getId(),
                review.getMerchantId(),
                review.getShopName(),
                review.getRating(),
                sanitize(review.getContent()),
                sanitize(review.getMerchantReply()),
                sanitize(review.getFollowUpContent()),
                review.getCreateTime()
        );
    }

    private static String sanitize(String value) {
        if (value == null) {
            return null;
        }
        String sanitized = ID_CARD_PATTERN.matcher(value).replaceAll("[身份证已隐藏]");
        sanitized = MOBILE_PATTERN.matcher(sanitized).replaceAll("[手机号已隐藏]");
        sanitized = EMAIL_PATTERN.matcher(sanitized).replaceAll("[邮箱已隐藏]");
        sanitized = sanitized.replaceAll("[\\r\\n]+", " ").replace('`', '\'').trim();
        return sanitized.length() <= 300 ? sanitized : sanitized.substring(0, 299) + "…";
    }
}
