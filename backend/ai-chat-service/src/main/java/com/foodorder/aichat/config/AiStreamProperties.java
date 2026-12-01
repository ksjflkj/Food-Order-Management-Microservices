package com.foodorder.aichat.config;

import jakarta.annotation.PostConstruct;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;

@Configuration
@ConfigurationProperties(prefix = "ai.stream")
public class AiStreamProperties {
    private int maxConcurrentPerInstance = 32;
    private int maxConcurrentPerUser = 2;
    private int maxConcurrentPerIp = 8;
    private Duration idleTimeout = Duration.ofSeconds(30);
    private Duration maxDuration = Duration.ofMinutes(5);

    public int getMaxConcurrentPerInstance() {
        return maxConcurrentPerInstance;
    }

    public void setMaxConcurrentPerInstance(int maxConcurrentPerInstance) {
        this.maxConcurrentPerInstance = maxConcurrentPerInstance;
    }

    public int getMaxConcurrentPerUser() {
        return maxConcurrentPerUser;
    }

    public void setMaxConcurrentPerUser(int maxConcurrentPerUser) {
        this.maxConcurrentPerUser = maxConcurrentPerUser;
    }

    public int getMaxConcurrentPerIp() {
        return maxConcurrentPerIp;
    }

    public void setMaxConcurrentPerIp(int maxConcurrentPerIp) {
        this.maxConcurrentPerIp = maxConcurrentPerIp;
    }

    public Duration getIdleTimeout() {
        return idleTimeout;
    }

    public void setIdleTimeout(Duration idleTimeout) {
        this.idleTimeout = idleTimeout;
    }

    public Duration getMaxDuration() {
        return maxDuration;
    }

    public void setMaxDuration(Duration maxDuration) {
        this.maxDuration = maxDuration;
    }

    @PostConstruct
    public void validate() {
        requirePositive(maxConcurrentPerInstance, "ai.stream.max-concurrent-per-instance");
        requirePositive(maxConcurrentPerUser, "ai.stream.max-concurrent-per-user");
        requirePositive(maxConcurrentPerIp, "ai.stream.max-concurrent-per-ip");
        requirePositive(idleTimeout, "ai.stream.idle-timeout");
        requirePositive(maxDuration, "ai.stream.max-duration");
        if (idleTimeout.compareTo(maxDuration) >= 0) {
            throw new IllegalStateException("ai.stream.idle-timeout must be less than ai.stream.max-duration");
        }
    }

    private static void requirePositive(int value, String name) {
        if (value <= 0) {
            throw new IllegalStateException(name + " must be greater than 0");
        }
    }

    private static void requirePositive(Duration value, String name) {
        if (value == null || value.isZero() || value.isNegative()) {
            throw new IllegalStateException(name + " must be greater than 0");
        }
    }
}
