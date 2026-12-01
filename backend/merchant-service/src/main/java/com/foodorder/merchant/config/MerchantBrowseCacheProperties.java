package com.foodorder.merchant.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;

/**
 * 用户端店铺浏览读缓存配置（首页店铺列表 + 店铺详情，全站高频入口）。
 * 缓存只加速读：Redis 不可用或关闭开关时读路径自动回源 DB，行为与引入缓存前一致。
 */
@ConfigurationProperties(prefix = "foodorder.merchant-browse-cache")
public record MerchantBrowseCacheProperties(
        /** 总开关：故障演练或排查缓存一致性问题时可整体关闭。 */
        @DefaultValue("true") boolean enabled,
        /** 店铺详情 TTL：rating/isOpen 的展示 staleness 上限（评审推送/开关店不做主动失效）。 */
        @DefaultValue("60s") Duration detailTtl,
        /** 无筛选首页列表 TTL：只影响新店上榜/排序变化的延迟。 */
        @DefaultValue("30s") Duration firstPageTtl,
        /** 「不存在/已下线」空值墓碑 TTL：挡住恶意遍历 merchantId 的持续回源。 */
        @DefaultValue("60s") Duration missingTtl,
        /** TTL 随机抖动上限，防止 key 同时过期造成回源惊群。 */
        @DefaultValue("10s") Duration ttlJitter) {

    public MerchantBrowseCacheProperties {
        requirePositive(detailTtl, "detailTtl");
        requirePositive(firstPageTtl, "firstPageTtl");
        requirePositive(missingTtl, "missingTtl");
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
