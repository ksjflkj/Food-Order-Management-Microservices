package com.foodorder.authuser.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * 收货地址资源边界。旧列表接口没有分页参数，因此读取上限与每用户可保存数量共用同一配置。
 */
@ConfigurationProperties(prefix = "foodorder.address")
public record AddressLimitProperties(
        @DefaultValue("100") int maxPerUser) {

    private static final int MAX_CONFIGURED_LIMIT = 500;

    public AddressLimitProperties {
        if (maxPerUser < 1 || maxPerUser > MAX_CONFIGURED_LIMIT) {
            throw new IllegalArgumentException(
                    "maxPerUser must be between 1 and " + MAX_CONFIGURED_LIMIT);
        }
    }
}
