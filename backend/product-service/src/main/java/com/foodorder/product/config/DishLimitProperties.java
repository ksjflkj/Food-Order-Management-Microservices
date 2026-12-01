package com.foodorder.product.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties(prefix = "foodorder.dish-limits")
public record DishLimitProperties(@DefaultValue("1000000") int maxStock) {
    public DishLimitProperties {
        if (maxStock < 1) {
            throw new IllegalArgumentException("maxStock must be positive");
        }
    }

    public static DishLimitProperties defaults() {
        return new DishLimitProperties(1000000);
    }
}
