package com.foodorder.order.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.ConstructorBinding;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;

@ConfigurationProperties(prefix = "foodorder.order")
public record OrderProperties(
        @DefaultValue("15m") Duration normalPaymentTimeout,
        @DefaultValue("5m") Duration seckillPaymentTimeout,
        @DefaultValue("2m") Duration seckillPaymentGraceAfterActivity,
        @DefaultValue("24h") Duration readyAutoCompleteTimeout,
        @DefaultValue("24h") Duration afterSalesWindow,
        @DefaultValue("100") int timeoutBatchSize
) {
    @ConstructorBinding
    public OrderProperties {
        if (timeoutBatchSize <= 0) {
            throw new IllegalArgumentException("timeoutBatchSize must be positive");
        }
    }

    public OrderProperties(
            Duration normalPaymentTimeout,
            Duration seckillPaymentTimeout) {
        this(normalPaymentTimeout, seckillPaymentTimeout, Duration.ofMinutes(2),
                Duration.ofHours(24), Duration.ofHours(24), 100);
    }

    public OrderProperties(
            Duration normalPaymentTimeout,
            Duration seckillPaymentTimeout,
            Duration seckillPaymentGraceAfterActivity) {
        this(normalPaymentTimeout, seckillPaymentTimeout, seckillPaymentGraceAfterActivity,
                Duration.ofHours(24), Duration.ofHours(24), 100);
    }

    public OrderProperties(
            Duration normalPaymentTimeout,
            Duration seckillPaymentTimeout,
            Duration seckillPaymentGraceAfterActivity,
            Duration readyAutoCompleteTimeout,
            Duration afterSalesWindow) {
        this(normalPaymentTimeout, seckillPaymentTimeout, seckillPaymentGraceAfterActivity,
                readyAutoCompleteTimeout, afterSalesWindow, 100);
    }

}
