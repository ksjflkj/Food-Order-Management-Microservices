package com.foodorder.marketing.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;

/**
 * 活动读缓存配置。getActiveActivities 处于下单折扣计算路径（每笔下单一次
 * DB 查询 + JSON 规则解析），且活动是运营低频配置的读多写少数据。
 * 缓存只加速读：Redis 不可用或关闭开关时读路径自动回源 DB，行为与引入缓存前一致。
 */
@ConfigurationProperties(prefix = "foodorder.activity-cache")
public record ActivityCacheProperties(
        /** 总开关：故障演练或排查缓存一致性问题时可整体关闭。 */
        @DefaultValue("true") boolean enabled,
        /**
         * TTL：读侧按时间窗过滤自然过期活动；主动失效失败时，TTL 限制旧配置
         * （包括降优惠、禁用和删除）继续生效的最长时间。参与实付金额，刻意取短值。
         */
        @DefaultValue("30s") Duration ttl,
        /** TTL 随机抖动上限，防止平台/商家两层 key 同时过期造成回源惊群。 */
        @DefaultValue("10s") Duration ttlJitter) {

    public ActivityCacheProperties {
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
