package com.foodorder.product.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;

/**
 * 用户侧菜品读缓存配置。菜单浏览是全站最高频读路径（此前每次请求直连 MySQL 多条 SQL），
 * 缓存只加速读：Redis 不可用或关闭开关时读路径自动回源 DB，行为与引入缓存前一致。
 */
@ConfigurationProperties(prefix = "foodorder.dish-cache")
public record DishCacheProperties(
        /** 总开关：故障演练或排查缓存一致性问题时可整体关闭。 */
        @DefaultValue("true") boolean enabled,
        /** 商家菜单列表缓存 TTL（秒级短缓存，库存展示的 staleness 上限）。 */
        @DefaultValue("30s") Duration menuTtl,
        /** 菜品详情缓存 TTL。 */
        @DefaultValue("60s") Duration detailTtl,
        /** 「菜品不存在/已下架」空值墓碑 TTL：挡住恶意遍历 dishId 的持续回源。 */
        @DefaultValue("60s") Duration missingTtl,
        /** TTL 随机抖动上限，防止批量写入的 key 同时过期造成回源惊群。 */
        @DefaultValue("10s") Duration ttlJitter) {

    public DishCacheProperties {
        requirePositive(menuTtl, "menuTtl");
        requirePositive(detailTtl, "detailTtl");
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
