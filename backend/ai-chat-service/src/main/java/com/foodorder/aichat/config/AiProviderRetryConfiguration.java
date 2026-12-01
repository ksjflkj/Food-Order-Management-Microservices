package com.foodorder.aichat.config;

import org.springframework.ai.retry.autoconfigure.SpringAiRetryProperties;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.beans.factory.annotation.Value;

import java.time.Duration;

/** Keeps provider retry attempts and backoff inside the AI request budget. */
@Configuration(proxyBeanMethods = false)
@ConditionalOnClass(SpringAiRetryProperties.class)
public class AiProviderRetryConfiguration {
    private static final int MAX_ALLOWED_ATTEMPTS = 3;

    @Bean
    public org.springframework.beans.factory.InitializingBean aiProviderRetryBudgetValidator(
            SpringAiRetryProperties properties
    ) {
        return () -> validate(properties);
    }

    @Bean
    public org.springframework.beans.factory.InitializingBean aiProviderSdkRetryValidator(
            @Value("${spring.ai.openai.max-retries:0}") int commonRetries,
            @Value("${spring.ai.openai.chat.max-retries:0}") int chatRetries
    ) {
        return () -> {
            if (commonRetries != 0 || chatRetries != 0) {
                throw new IllegalStateException("OpenAI SDK max-retries must be 0; spring.ai.retry owns the provider retry budget");
            }
        };
    }

    static void validate(SpringAiRetryProperties properties) {
        int maxAttempts = properties.getMaxAttempts();
        if (maxAttempts <= 0 || maxAttempts > MAX_ALLOWED_ATTEMPTS) {
            throw new IllegalStateException(
                    "spring.ai.retry.max-attempts must be between 1 and " + MAX_ALLOWED_ATTEMPTS);
        }
        SpringAiRetryProperties.Backoff backoff = properties.getBackoff();
        requirePositive(backoff.getInitialInterval(), "spring.ai.retry.backoff.initial-interval");
        requirePositive(backoff.getMaxInterval(), "spring.ai.retry.backoff.max-interval");
        if (backoff.getMultiplier() < 1) {
            throw new IllegalStateException(
                    "spring.ai.retry.backoff.multiplier must be at least 1");
        }
        if (backoff.getMaxInterval().compareTo(backoff.getInitialInterval()) < 0) {
            throw new IllegalStateException(
                    "spring.ai.retry.backoff.max-interval must be at least initial-interval");
        }
    }

    private static void requirePositive(Duration value, String name) {
        if (value == null || value.isZero() || value.isNegative()) {
            throw new IllegalStateException(name + " must be greater than 0");
        }
    }
}
