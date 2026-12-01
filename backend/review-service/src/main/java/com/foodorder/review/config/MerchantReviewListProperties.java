package com.foodorder.review.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * 公开店铺评价列表的响应上限。
 *
 * <p>旧接口返回 {@code List} 而没有分页参数，必须在服务端固定边界，避免冷缓存时把整店评价
 * 读入 JVM 并通过一次响应返回。结果按最新评价优先，客户端如需历史评价应使用分页接口（后续兼容扩展）。
 */
@ConfigurationProperties(prefix = "foodorder.merchant-review-list")
public record MerchantReviewListProperties(
        @DefaultValue("100") int publicLimit) {

    private static final int MAX_PUBLIC_LIMIT = 500;

    public MerchantReviewListProperties {
        if (publicLimit < 1 || publicLimit > MAX_PUBLIC_LIMIT) {
            throw new IllegalArgumentException(
                    "publicLimit must be between 1 and " + MAX_PUBLIC_LIMIT);
        }
    }
}
