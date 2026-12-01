package com.foodorder.aichat.config;

import jakarta.annotation.PostConstruct;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;

/**
 * Bounds synchronous provider calls before they can consume request threads.
 */
@Configuration
@ConfigurationProperties(prefix = "ai.provider.sync-call")
public class AiProviderSyncCallProperties {
    private Duration deadline = Duration.ofSeconds(25);
    private int maxConcurrentCalls = 4;

    public Duration getDeadline() {
        return deadline;
    }

    public void setDeadline(Duration deadline) {
        this.deadline = deadline;
    }

    public int getMaxConcurrentCalls() {
        return maxConcurrentCalls;
    }

    public void setMaxConcurrentCalls(int maxConcurrentCalls) {
        this.maxConcurrentCalls = maxConcurrentCalls;
    }

    @PostConstruct
    public void validate() {
        if (deadline == null || deadline.isZero() || deadline.isNegative()) {
            throw new IllegalStateException("ai.provider.sync-call.deadline must be greater than 0");
        }
        try {
            if (deadline.toNanos() <= 0) {
                throw new IllegalStateException("ai.provider.sync-call.deadline is too large");
            }
        } catch (ArithmeticException overflow) {
            throw new IllegalStateException("ai.provider.sync-call.deadline is too large", overflow);
        }
        if (maxConcurrentCalls <= 0) {
            throw new IllegalStateException(
                    "ai.provider.sync-call.max-concurrent-calls must be greater than 0");
        }
    }
}
