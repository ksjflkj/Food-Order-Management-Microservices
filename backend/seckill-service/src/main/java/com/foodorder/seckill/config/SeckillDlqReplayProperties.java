package com.foodorder.seckill.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.ConstructorBinding;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;

@ConfigurationProperties(prefix = "foodorder.seckill.dlq-replay")
public record SeckillDlqReplayProperties(
        @DefaultValue("5") int maxBatchSize,
        @DefaultValue("5") int permitsPerSecond,
        @DefaultValue("1s") Duration window,
        @DefaultValue("foodorder:seckill:dlq:replay-budget") String keyPrefix,
        @DefaultValue("10m") Duration claimTimeout) {

    @ConstructorBinding
    public SeckillDlqReplayProperties {
        if (maxBatchSize <= 0 || maxBatchSize > 100) {
            throw new IllegalArgumentException("maxBatchSize must be between 1 and 100");
        }
        if (permitsPerSecond <= 0) {
            throw new IllegalArgumentException("permitsPerSecond must be positive");
        }
        if (window == null || window.isZero() || window.isNegative()
                || window.getNano() != 0) {
            throw new IllegalArgumentException(
                    "window must be a positive whole number of seconds");
        }
        if (keyPrefix == null || keyPrefix.isBlank()) {
            throw new IllegalArgumentException("keyPrefix must not be blank");
        }
        if (claimTimeout == null || claimTimeout.isZero() || claimTimeout.isNegative()) {
            throw new IllegalArgumentException("claimTimeout must be positive");
        }
        Math.multiplyExact((long) permitsPerSecond, window.toSeconds());
        if (maxBatchSize > Math.multiplyExact(
                (long) permitsPerSecond, window.toSeconds())) {
            throw new IllegalArgumentException(
                    "maxBatchSize must not exceed the replay budget per window");
        }
    }

    public long permitsPerWindow() {
        return Math.multiplyExact((long) permitsPerSecond, window.toSeconds());
    }
}
