package com.foodorder.aichat.resilience;

import com.foodorder.aichat.config.AiStreamProperties;
import com.foodorder.common.exception.BusinessException;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

@Component
public class AiStreamConcurrencyRegistry {
    private static final String UNKNOWN_IP = "unknown";
    private static final String BUSY_MESSAGE = "智能助手当前请求较多，请稍后重试";

    private final int maxConcurrentPerInstance;
    private final int maxConcurrentPerUser;
    private final int maxConcurrentPerIp;
    private final Map<Long, Integer> activeByUser = new HashMap<>();
    private final Map<String, Integer> activeByIp = new HashMap<>();
    private final AiStreamMetrics metrics;
    private final AiStreamClusterQuota clusterQuota;
    private int activeInstance;

    @Autowired
    public AiStreamConcurrencyRegistry(
            AiStreamProperties properties,
            AiStreamMetrics metrics,
            AiStreamClusterQuota clusterQuota
    ) {
        this(properties, metrics, clusterQuota, true);
    }

    public AiStreamConcurrencyRegistry(AiStreamProperties properties, AiStreamMetrics metrics) {
        this(properties, metrics, AiStreamClusterQuota.disabled(), true);
    }

    public AiStreamConcurrencyRegistry(AiStreamProperties properties) {
        this(properties, AiStreamMetrics.noop(), AiStreamClusterQuota.disabled(), false);
    }

    AiStreamConcurrencyRegistry(
            AiStreamProperties properties,
            AiStreamMetrics metrics,
            AiStreamClusterQuota clusterQuota,
            boolean bindMetrics
    ) {
        properties.validate();
        this.maxConcurrentPerInstance = properties.getMaxConcurrentPerInstance();
        this.maxConcurrentPerUser = properties.getMaxConcurrentPerUser();
        this.maxConcurrentPerIp = properties.getMaxConcurrentPerIp();
        this.metrics = metrics;
        this.clusterQuota = clusterQuota;
        if (bindMetrics) {
            metrics.bind(this);
        }
    }

    public Lease acquire(Long userId, String clientIp) {
        String normalizedIp = normalizeIp(clientIp);
        acquireLocal(userId, normalizedIp);
        AiStreamClusterQuota.Lease clusterLease;
        try {
            clusterLease = clusterQuota.acquire();
        } catch (RuntimeException | Error exception) {
            release(userId, normalizedIp);
            throw exception;
        }
        return new Lease(this, userId, normalizedIp, clusterLease);
    }

    private synchronized void acquireLocal(Long userId, String normalizedIp) {
        if (activeInstance >= maxConcurrentPerInstance) {
            metrics.recordAdmissionRejection(AiStreamMetrics.RejectionScope.INSTANCE);
            throw new BusinessException(429, BUSY_MESSAGE, "1");
        }
        if (activeByUser.getOrDefault(userId, 0) >= maxConcurrentPerUser) {
            metrics.recordAdmissionRejection(AiStreamMetrics.RejectionScope.USER);
            throw new BusinessException(429, BUSY_MESSAGE, "1");
        }
        if (activeByIp.getOrDefault(normalizedIp, 0) >= maxConcurrentPerIp) {
            metrics.recordAdmissionRejection(AiStreamMetrics.RejectionScope.IP);
            throw new BusinessException(429, BUSY_MESSAGE, "1");
        }
        activeInstance++;
        activeByUser.merge(userId, 1, Integer::sum);
        activeByIp.merge(normalizedIp, 1, Integer::sum);
    }

    private synchronized void release(Long userId, String clientIp) {
        activeInstance--;
        decrement(activeByUser, userId);
        decrement(activeByIp, clientIp);
    }

    private static <K> void decrement(Map<K, Integer> counts, K key) {
        counts.computeIfPresent(key, (ignored, current) -> current <= 1 ? null : current - 1);
    }

    private static String normalizeIp(String clientIp) {
        return StringUtils.hasText(clientIp) ? clientIp.trim() : UNKNOWN_IP;
    }

    synchronized int activeInstanceCount() {
        return activeInstance;
    }

    synchronized int activeUserCount(Long userId) {
        return activeByUser.getOrDefault(userId, 0);
    }

    synchronized int activeIpCount(String clientIp) {
        return activeByIp.getOrDefault(normalizeIp(clientIp), 0);
    }

    public static final class Lease implements AutoCloseable {
        private final AiStreamConcurrencyRegistry registry;
        private final Long userId;
        private final String clientIp;
        private final AiStreamClusterQuota.Lease clusterLease;
        private final AtomicBoolean closed = new AtomicBoolean();

        private Lease(
                AiStreamConcurrencyRegistry registry,
                Long userId,
                String clientIp,
                AiStreamClusterQuota.Lease clusterLease
        ) {
            this.registry = registry;
            this.userId = userId;
            this.clientIp = clientIp;
            this.clusterLease = clusterLease;
        }

        @Override
        public void close() {
            if (closed.compareAndSet(false, true)) {
                registry.release(userId, clientIp);
                clusterLease.close();
            }
        }
    }
}
