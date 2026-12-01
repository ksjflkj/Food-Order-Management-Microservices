package com.foodorder.seckill.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.ConstructorBinding;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * The Hikari settings that participate in the seckill consumer capacity
 * budget.  The prefix intentionally matches Spring Boot's datasource binding
 * so an environment override cannot silently bypass the startup check.
 */
@ConfigurationProperties(prefix = "spring.datasource.hikari")
public record SeckillDbPoolProperties(
        @DefaultValue("10") int maximumPoolSize,
        @DefaultValue("2") int minimumIdle,
        @DefaultValue("2000") long connectionTimeout) {

    @ConstructorBinding
    public SeckillDbPoolProperties {
        if (maximumPoolSize <= 0) {
            throw new IllegalArgumentException("maximumPoolSize must be positive");
        }
        if (minimumIdle < 0 || minimumIdle > maximumPoolSize) {
            throw new IllegalArgumentException(
                    "minimumIdle must be between 0 and maximumPoolSize");
        }
        if (connectionTimeout <= 0) {
            throw new IllegalArgumentException("connectionTimeout must be positive");
        }
    }

    public static SeckillDbPoolProperties defaults() {
        return new SeckillDbPoolProperties(10, 2, 2000);
    }
}
