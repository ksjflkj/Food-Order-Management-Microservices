package com.foodorder.merchant.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.ConstructorBinding;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;

/** Bounds one merchant notification outbox scan before stale lease recovery can race it. */
@ConfigurationProperties(prefix = "foodorder.merchant.notification-dispatch")
public record MerchantNotificationDispatchProperties(
        @DefaultValue("60s") Duration batchDeadline
) {
    private static final Duration STALE_PROCESSING_LEASE = Duration.ofMinutes(5);

    @ConstructorBinding
    public MerchantNotificationDispatchProperties {
        if (batchDeadline == null || batchDeadline.isZero() || batchDeadline.isNegative()) {
            throw new IllegalArgumentException("batchDeadline must be positive");
        }
        if (batchDeadline.compareTo(STALE_PROCESSING_LEASE) >= 0) {
            throw new IllegalArgumentException("batchDeadline must be less than 5 minutes");
        }
    }
}
