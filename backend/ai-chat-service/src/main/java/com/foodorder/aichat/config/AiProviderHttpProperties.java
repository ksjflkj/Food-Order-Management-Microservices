package com.foodorder.aichat.config;

import jakarta.annotation.PostConstruct;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;

/**
 * Transport budgets for synchronous and streaming AI provider calls.
 *
 * <p>The same read budget is applied to the blocking RestClient and the
 * Reactor Netty WebClient used by Spring AI's OpenAI adapter.</p>
 */
@Configuration
@ConfigurationProperties(prefix = "ai.provider.http")
public class AiProviderHttpProperties {
    private Duration connectTimeout = Duration.ofSeconds(3);
    private Duration syncReadTimeout = Duration.ofSeconds(8);
    private Duration readTimeout = Duration.ofSeconds(60);

    public Duration getConnectTimeout() {
        return connectTimeout;
    }

    public void setConnectTimeout(Duration connectTimeout) {
        this.connectTimeout = connectTimeout;
    }

    public Duration getReadTimeout() {
        return readTimeout;
    }

    public void setReadTimeout(Duration readTimeout) {
        this.readTimeout = readTimeout;
    }

    public Duration getSyncReadTimeout() {
        return syncReadTimeout;
    }

    public void setSyncReadTimeout(Duration syncReadTimeout) {
        this.syncReadTimeout = syncReadTimeout;
    }

    @PostConstruct
    public void validate() {
        requireTimeout(connectTimeout, "ai.provider.http.connect-timeout");
        requireTimeout(syncReadTimeout, "ai.provider.http.sync-read-timeout");
        requireTimeout(readTimeout, "ai.provider.http.read-timeout");
    }

    private static void requireTimeout(Duration value, String name) {
        if (value == null || value.isZero() || value.isNegative()) {
            throw new IllegalStateException(name + " must be greater than 0");
        }
        try {
            long millis = value.toMillis();
            if (millis <= 0 || millis > Integer.MAX_VALUE) {
                throw new IllegalStateException(name + " must fit in a positive 32-bit millisecond value");
            }
        } catch (ArithmeticException overflow) {
            throw new IllegalStateException(name + " is too large", overflow);
        }
    }
}
