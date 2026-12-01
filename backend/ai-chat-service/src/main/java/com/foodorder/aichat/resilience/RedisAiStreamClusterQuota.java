package com.foodorder.aichat.resilience;

import com.foodorder.aichat.config.AiStreamClusterQuotaProperties;
import com.foodorder.aichat.config.AiStreamProperties;
import com.foodorder.common.exception.BusinessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

@Component
public class RedisAiStreamClusterQuota implements AiStreamClusterQuota {
    private static final long ALLOWED = 1L;
    private static final RedisScript<Long> ACQUIRE_SCRIPT = new DefaultRedisScript<>("""
            local redisTime = redis.call('TIME')
            local nowMillis = redisTime[1] * 1000 + math.floor(redisTime[2] / 1000)
            redis.call('ZREMRANGEBYSCORE', KEYS[1], '-inf', nowMillis)
            if redis.call('ZCARD', KEYS[1]) >= tonumber(ARGV[1]) then
                return 0
            end
            local leaseMillis = tonumber(ARGV[2])
            redis.call('ZADD', KEYS[1], nowMillis + leaseMillis, ARGV[3])
            redis.call('PEXPIRE', KEYS[1], leaseMillis)
            return 1
            """, Long.class);
    private static final RedisScript<Long> RELEASE_SCRIPT = new DefaultRedisScript<>("""
            local removed = redis.call('ZREM', KEYS[1], ARGV[1])
            if redis.call('ZCARD', KEYS[1]) == 0 then
                redis.call('DEL', KEYS[1])
            end
            return removed
            """, Long.class);

    private final StringRedisTemplate redisTemplate;
    private final AiStreamClusterQuotaProperties properties;
    private final AiStreamMetrics metrics;

    public RedisAiStreamClusterQuota(
            StringRedisTemplate redisTemplate,
            AiStreamClusterQuotaProperties properties,
            AiStreamProperties streamProperties,
            AiStreamMetrics metrics
    ) {
        properties.validateAgainst(streamProperties);
        this.redisTemplate = redisTemplate;
        this.properties = properties;
        this.metrics = metrics;
    }

    @Override
    public Lease acquire() {
        if (!properties.isEnabled()) return () -> { };

        String token = UUID.randomUUID().toString();
        Long result;
        try {
            result = redisTemplate.execute(
                    ACQUIRE_SCRIPT,
                    List.of(clusterKey()),
                    String.valueOf(properties.getMaxConcurrent()),
                    String.valueOf(properties.getLeaseDuration().toMillis()),
                    token);
        } catch (RuntimeException exception) {
            metrics.recordClusterLeaseOutcome(AiStreamMetrics.ClusterLeaseOutcome.UNAVAILABLE);
            throw unavailable();
        }
        if (Long.valueOf(ALLOWED).equals(result)) {
            metrics.recordClusterLeaseOutcome(AiStreamMetrics.ClusterLeaseOutcome.ALLOWED);
            return new RedisLease(token);
        }
        if (Long.valueOf(0L).equals(result)) {
            metrics.recordAdmissionRejection(AiStreamMetrics.RejectionScope.CLUSTER);
            metrics.recordClusterLeaseOutcome(AiStreamMetrics.ClusterLeaseOutcome.REJECTED);
            throw new BusinessException(429, "智能助手集群并发已达上限，请稍后重试", "1");
        }
        metrics.recordClusterLeaseOutcome(AiStreamMetrics.ClusterLeaseOutcome.UNAVAILABLE);
        throw unavailable();
    }

    String clusterKey() {
        return properties.getKeyPrefix().trim() + ":leases";
    }

    private void release(String token) {
        try {
            Long result = redisTemplate.execute(
                    RELEASE_SCRIPT,
                    List.of(clusterKey()),
                    token);
            if (result == null) {
                metrics.recordClusterLeaseOutcome(
                        AiStreamMetrics.ClusterLeaseOutcome.RELEASE_FAILED);
            }
        } catch (RuntimeException exception) {
            metrics.recordClusterLeaseOutcome(AiStreamMetrics.ClusterLeaseOutcome.RELEASE_FAILED);
        }
    }

    private static BusinessException unavailable() {
        return new BusinessException(503, "智能助手集群配额暂不可用，请稍后重试", "1");
    }

    private final class RedisLease implements Lease {
        private final String token;
        private final AtomicBoolean closed = new AtomicBoolean();

        private RedisLease(String token) {
            this.token = token;
        }

        @Override
        public void close() {
            if (closed.compareAndSet(false, true)) {
                release(token);
            }
        }
    }
}
