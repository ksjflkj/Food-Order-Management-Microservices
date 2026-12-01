package com.foodorder.notification.sse;

import com.foodorder.common.exception.BusinessException;
import com.foodorder.notification.config.NotificationSseProperties;
import com.foodorder.notification.metrics.NotificationSseMetrics;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

@Component
public class RedisNotificationSseClusterQuota implements NotificationSseClusterQuota {
    private static final long ALLOWED = 1L;
    /**
     * 领租约。分数存的是「这条租约什么时候到期」，用 Redis 自己的 TIME 取当前时刻，
     * 免掉各副本之间的时钟偏差。
     *
     * <p>键级 TTL 由 <strong>最晚到期的那条租约</strong>决定，不能用本次调用的
     * {@code leaseMillis}：这个 ZSET 装的是整个集群的租约，而各副本的
     * {@code cluster-lease-duration} 在滚动发布或环境漂移时可以不一样。谁的租约短，谁就把
     * 整把钥匙的 TTL 压到自己那条的长度；键一到期，还活着的长租约会跟着一起消失，
     * {@code ZCARD} 归零而真实 SSE 连接还开着——集群上限静默变成「没有上限」，而且不会有任何
     * 症状（配额本来就不打日志，读到 0 和真的没人连是一样的）。按最晚到期时间设 TTL 之后，
     * 「键活得至少和它装的最长租约一样久」这条不变式就与调用方的配置无关了。</p>
     */
    private static final RedisScript<Long> ACQUIRE_SCRIPT = new DefaultRedisScript<>("""
            local redisTime = redis.call('TIME')
            local nowMillis = redisTime[1] * 1000 + math.floor(redisTime[2] / 1000)
            redis.call('ZREMRANGEBYSCORE', KEYS[1], '-inf', nowMillis)
            if redis.call('ZCARD', KEYS[1]) >= tonumber(ARGV[1]) then
                return 0
            end
            local leaseMillis = tonumber(ARGV[2])
            redis.call('ZADD', KEYS[1], nowMillis + leaseMillis, ARGV[3])
            local newest = redis.call('ZRANGE', KEYS[1], -1, -1, 'WITHSCORES')
            local ttlMillis = math.floor(tonumber(newest[2]) - nowMillis)
            if ttlMillis < 1 then
                ttlMillis = 1
            end
            redis.call('PEXPIRE', KEYS[1], ttlMillis)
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
    private final NotificationSseProperties properties;
    private final NotificationSseMetrics metrics;

    public RedisNotificationSseClusterQuota(
            StringRedisTemplate redisTemplate,
            NotificationSseProperties properties,
            NotificationSseMetrics metrics
    ) {
        properties.validate();
        this.redisTemplate = redisTemplate;
        this.properties = properties;
        this.metrics = metrics;
    }

    @Override
    public Lease acquire() {
        if (!properties.isClusterQuotaEnabled()) {
            return () -> { };
        }

        String token = UUID.randomUUID().toString();
        Long result;
        try {
            result = redisTemplate.execute(
                    ACQUIRE_SCRIPT,
                    List.of(clusterKey()),
                    String.valueOf(properties.getClusterMaxConnections()),
                    String.valueOf(properties.getClusterLeaseDuration().toMillis()),
                    token);
        } catch (RuntimeException exception) {
            metrics.recordClusterLeaseOutcome(NotificationSseMetrics.ClusterLeaseOutcome.UNAVAILABLE);
            throw unavailable();
        }
        if (Long.valueOf(ALLOWED).equals(result)) {
            metrics.recordClusterLeaseOutcome(NotificationSseMetrics.ClusterLeaseOutcome.ALLOWED);
            return new RedisLease(token);
        }
        if (Long.valueOf(0L).equals(result)) {
            metrics.recordRejection(NotificationSseMetrics.RejectionScope.CLUSTER);
            metrics.recordClusterLeaseOutcome(NotificationSseMetrics.ClusterLeaseOutcome.REJECTED);
            throw new BusinessException(429, "通知服务集群连接数已达上限，请稍后重试", "1");
        }
        metrics.recordClusterLeaseOutcome(NotificationSseMetrics.ClusterLeaseOutcome.UNAVAILABLE);
        throw unavailable();
    }

    String clusterKey() {
        return properties.getClusterKeyPrefix().trim() + ":leases";
    }

    private void release(String token) {
        try {
            Long result = redisTemplate.execute(RELEASE_SCRIPT, List.of(clusterKey()), token);
            if (result == null) {
                metrics.recordClusterLeaseOutcome(NotificationSseMetrics.ClusterLeaseOutcome.RELEASE_FAILED);
            }
        } catch (RuntimeException exception) {
            metrics.recordClusterLeaseOutcome(NotificationSseMetrics.ClusterLeaseOutcome.RELEASE_FAILED);
        }
    }

    private static BusinessException unavailable() {
        return new BusinessException(503, "通知服务集群连接配额暂不可用，请稍后重试", "1");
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
