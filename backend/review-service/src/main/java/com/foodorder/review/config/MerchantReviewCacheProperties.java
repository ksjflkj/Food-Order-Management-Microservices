package com.foodorder.review.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;

/**
 * 店铺评价列表读缓存配置。listMerchantReviews 是店铺页高频入口：
 * 每次全量拉取可见评价并 enrich（两次跨服务 RPC）。缓存只加速读：
 * Redis 不可用或关闭开关时读路径自动回源 DB，行为与引入缓存前一致。
 */
@ConfigurationProperties(prefix = "foodorder.merchant-review-cache")
public record MerchantReviewCacheProperties(
        /** 总开关：故障演练或排查缓存一致性问题时可整体关闭。 */
        @DefaultValue("true") boolean enabled,
        /** 列表 TTL：新评价/回复/追评/屏蔽后的展示延迟上限。 */
        @DefaultValue("60s") Duration ttl,
        /** TTL 随机抖动上限，防止多店铺 key 同时过期造成回源惊群。 */
        @DefaultValue("10s") Duration ttlJitter) {

    public MerchantReviewCacheProperties {
        requirePositive(ttl, "ttl");
        if (ttlJitter == null || ttlJitter.isNegative()) {
            throw new IllegalArgumentException("ttlJitter must not be negative");
        }
    }

    private static void requirePositive(Duration value, String name) {
        if (value == null || value.isZero() || value.isNegative()) {
            throw new IllegalArgumentException(name + " must be positive");
        }
    }
}
