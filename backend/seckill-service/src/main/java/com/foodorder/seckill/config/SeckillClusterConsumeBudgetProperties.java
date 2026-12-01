package com.foodorder.seckill.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.ConstructorBinding;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;

@ConfigurationProperties(prefix = "foodorder.seckill.cluster-consume-budget")
public record SeckillClusterConsumeBudgetProperties(
        @DefaultValue("false") boolean enabled,
        @DefaultValue("0") int permitsPerSecond,
        @DefaultValue("1s") Duration window,
        @DefaultValue("foodorder:seckill:mq:consume-budget") String keyPrefix) {

    @ConstructorBinding
    public SeckillClusterConsumeBudgetProperties {
        if (permitsPerSecond < 0) {
            throw new IllegalArgumentException("permitsPerSecond must not be negative");
        }
        if (enabled && permitsPerSecond <= 0) {
            throw new IllegalArgumentException(
                    "permitsPerSecond must be positive when cluster consume budget is enabled");
        }
        if (window == null || window.isZero() || window.isNegative()
                || window.getNano() != 0) {
            throw new IllegalArgumentException("window must be a positive whole number of seconds");
        }
        if (keyPrefix == null || keyPrefix.isBlank() || keyPrefix.length() > 200) {
            throw new IllegalArgumentException("keyPrefix must be between 1 and 200 characters");
        }
        try {
            Math.multiplyExact((long) permitsPerSecond, window.toSeconds());
        } catch (ArithmeticException ex) {
            throw new IllegalArgumentException("cluster consume budget is too large", ex);
        }
    }

    public long permitsPerWindow() {
        return Math.multiplyExact((long) permitsPerSecond, window.toSeconds());
    }
}
