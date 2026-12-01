package com.foodorder.authuser.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;

/**
 * 用户摘要读缓存配置。/internal/user/summaries 被 order/review 等服务在每个
 * 列表页批量拉取（昵称/头像读极多写极少），缓存只加速读：Redis 不可用或关闭
 * 开关时读路径自动回源 DB，行为与引入缓存前一致。
 */
@ConfigurationProperties(prefix = "foodorder.user-summary-cache")
public record UserSummaryCacheProperties(
        /** 总开关：故障演练或排查缓存一致性问题时可整体关闭。 */
        @DefaultValue("true") boolean enabled,
        /** 摘要 TTL：昵称/头像展示晚几分钟更新无碍，取较长 TTL 换命中率。 */
        @DefaultValue("10m") Duration ttl,
        /** 「用户不存在」空值墓碑 TTL：挡住恶意遍历 userId 的持续回源。 */
        @DefaultValue("60s") Duration missingTtl,
        /** TTL 随机抖动上限，防止批量写入的 key 同时过期造成回源惊群。 */
        @DefaultValue("60s") Duration ttlJitter) {

    public UserSummaryCacheProperties {
        requirePositive(ttl, "ttl");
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
