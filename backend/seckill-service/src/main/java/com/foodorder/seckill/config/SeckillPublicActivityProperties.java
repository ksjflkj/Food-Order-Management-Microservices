package com.foodorder.seckill.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * 用户端公开秒杀活动列表的资源边界。
 *
 * <p>旧接口返回 {@code List} 而没有分页参数，必须在服务端固定上限，避免活动量增长时
 * 一次性加载全部活动并放大物化统计与商品/商户补全请求。
 */
@ConfigurationProperties(prefix = "foodorder.seckill.public-activity")
public record SeckillPublicActivityProperties(
        @DefaultValue("100") int visibleLimit) {

    private static final int MAX_VISIBLE_LIMIT = 500;

    public SeckillPublicActivityProperties {
        if (visibleLimit < 1 || visibleLimit > MAX_VISIBLE_LIMIT) {
            throw new IllegalArgumentException(
                    "visibleLimit must be between 1 and " + MAX_VISIBLE_LIMIT);
        }
    }
}
