package com.foodorder.review.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;

/** Bounds the complete owner-scoped assistant review insight request. */
@ConfigurationProperties(prefix = "foodorder.merchant-review-insight")
public record MerchantReviewInsightProperties(
        @DefaultValue("4s") Duration deadline
) {
    private static final Duration MAX_DEADLINE = Duration.ofSeconds(30);

    public MerchantReviewInsightProperties {
        if (deadline == null || deadline.isZero() || deadline.isNegative()) {
            throw new IllegalArgumentException("deadline must be positive");
        }
        if (deadline.compareTo(MAX_DEADLINE) > 0) {
            throw new IllegalArgumentException("deadline must not exceed " + MAX_DEADLINE);
        }
        try {
            deadline.toNanos();
        } catch (ArithmeticException overflow) {
            throw new IllegalArgumentException("deadline is too large", overflow);
        }
    }
}
