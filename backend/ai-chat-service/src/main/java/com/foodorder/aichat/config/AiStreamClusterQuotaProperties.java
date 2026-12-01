package com.foodorder.aichat.config;

import jakarta.annotation.PostConstruct;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.StringUtils;

import java.time.Duration;

@Configuration
@ConfigurationProperties(prefix = "ai.stream.cluster-quota")
public class AiStreamClusterQuotaProperties {
    private boolean enabled;
    private int maxConcurrent;
    private Duration leaseDuration = Duration.ofMinutes(6);
    private String keyPrefix = "foodorder:ai:stream:cluster";

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public int getMaxConcurrent() {
        return maxConcurrent;
    }

    public void setMaxConcurrent(int maxConcurrent) {
        this.maxConcurrent = maxConcurrent;
    }

    public Duration getLeaseDuration() {
        return leaseDuration;
    }

    public void setLeaseDuration(Duration leaseDuration) {
        this.leaseDuration = leaseDuration;
    }

    public String getKeyPrefix() {
        return keyPrefix;
    }

    public void setKeyPrefix(String keyPrefix) {
        this.keyPrefix = keyPrefix;
    }

    @PostConstruct
    public void validate() {
        if (!enabled) return;
        if (maxConcurrent <= 0) {
            throw new IllegalStateException(
                    "ai.stream.cluster-quota.max-concurrent must be greater than 0 when enabled");
        }
        if (leaseDuration == null || leaseDuration.isZero() || leaseDuration.isNegative()) {
            throw new IllegalStateException(
                    "ai.stream.cluster-quota.lease-duration must be greater than 0 when enabled");
        }
        if (!StringUtils.hasText(keyPrefix)) {
            throw new IllegalStateException(
                    "ai.stream.cluster-quota.key-prefix must not be blank when enabled");
        }
    }

    public void validateAgainst(AiStreamProperties streamProperties) {
        validate();
        if (enabled && leaseDuration.compareTo(streamProperties.getMaxDuration()) <= 0) {
            throw new IllegalStateException(
                    "ai.stream.cluster-quota.lease-duration must be greater than ai.stream.max-duration");
        }
    }
}
