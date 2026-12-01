package com.foodorder.common.resilience;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

@ConfigurationProperties(prefix = "foodorder.feign.read-retry")
public class FeignReadRetryProperties {
    private Duration minBackoff = Duration.ofMillis(50);
    private Duration maxBackoff = Duration.ofMillis(200);

    public Duration getMinBackoff() {
        return minBackoff;
    }

    public void setMinBackoff(Duration minBackoff) {
        this.minBackoff = minBackoff;
    }

    public Duration getMaxBackoff() {
        return maxBackoff;
    }

    public void setMaxBackoff(Duration maxBackoff) {
        this.maxBackoff = maxBackoff;
    }
}
