package com.foodorder.notification.config;

import jakarta.annotation.PostConstruct;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;

/**
 * Notification SSE resource limits. Values are deliberately local-instance
 * limits; an optional cluster-wide connection policy is enforced with Redis.
 */
@ConfigurationProperties(prefix = "notification.sse")
@Configuration
@Getter
@Setter
public class NotificationSseProperties {
    private int maxConnectionsPerOwner = 10;
    private int maxConnectionsPerInstance = 256;
    private int maxPendingEventsPerEmitter = 32;
    private int sendThreads = 4;
    private int sendExecutorQueueCapacity = 256;
    private Duration heartbeatInterval = Duration.ofSeconds(30);
    private Duration timeout = Duration.ofMinutes(30);
    private int broadcastMinSubscribers = 1;
    private int broadcastListenerThreads = 2;
    private int broadcastListenerQueueCapacity = 256;
    private boolean clusterQuotaEnabled;
    private int clusterMaxConnections;
    private Duration clusterLeaseDuration = Duration.ofMinutes(31);
    private String clusterKeyPrefix = "foodorder:notification:sse:cluster";

    /**
     * Validate at bean creation time so an invalid deployment fails before it
     * can accept a connection.
     */
    @PostConstruct
    public void validate() {
        requirePositive(maxConnectionsPerOwner, "maxConnectionsPerOwner");
        requirePositive(maxConnectionsPerInstance, "maxConnectionsPerInstance");
        requirePositive(maxPendingEventsPerEmitter, "maxPendingEventsPerEmitter");
        requirePositive(sendThreads, "sendThreads");
        requirePositive(sendExecutorQueueCapacity, "sendExecutorQueueCapacity");
        requirePositive(heartbeatInterval, "heartbeatInterval");
        requirePositive(timeout, "timeout");
        requirePositive(broadcastMinSubscribers, "broadcastMinSubscribers");
        requirePositive(broadcastListenerThreads, "broadcastListenerThreads");
        requirePositive(broadcastListenerQueueCapacity, "broadcastListenerQueueCapacity");
        if (heartbeatInterval.compareTo(timeout) >= 0) {
            throw new IllegalArgumentException("heartbeatInterval must be shorter than timeout");
        }
        if (maxConnectionsPerInstance < maxConnectionsPerOwner) {
            throw new IllegalArgumentException(
                    "maxConnectionsPerInstance must be greater than or equal to maxConnectionsPerOwner");
        }
        if (maxConnectionsPerInstance > sendThreads + sendExecutorQueueCapacity) {
            throw new IllegalArgumentException(
                    "maxConnectionsPerInstance must not exceed sendThreads + sendExecutorQueueCapacity");
        }
        if (clusterQuotaEnabled) {
            requirePositive(clusterMaxConnections, "clusterMaxConnections");
            requirePositive(clusterLeaseDuration, "clusterLeaseDuration");
            if (clusterLeaseDuration.compareTo(timeout) <= 0) {
                throw new IllegalArgumentException("clusterLeaseDuration must be longer than timeout");
            }
            if (clusterKeyPrefix == null || clusterKeyPrefix.isBlank()) {
                throw new IllegalArgumentException("clusterKeyPrefix must not be blank");
            }
        }
    }

    private static void requirePositive(Duration value, String name) {
        if (value == null || value.isZero() || value.isNegative()) {
            throw new IllegalArgumentException(name + " must be positive");
        }
    }

    private static void requirePositive(int value, String name) {
        if (value <= 0) {
            throw new IllegalArgumentException(name + " must be positive");
        }
    }
}
