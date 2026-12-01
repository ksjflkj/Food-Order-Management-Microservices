package com.foodorder.seckill.metrics;

import com.foodorder.seckill.mapper.SeckillDlqIsolationMessageMapper;
import com.foodorder.seckill.mq.SeckillTerminalDlqIsolationConsumer;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;

@Component
public class SeckillDlqIsolationMetrics {
    public static final String BACKLOG_METRIC = "foodorder.seckill.dlq.isolation.backlog";
    public static final String OLDEST_AGE_METRIC =
            "foodorder.seckill.dlq.isolation.oldest.age.seconds";

    private final SeckillDlqIsolationMessageMapper mapper;
    private final Clock clock;

    public SeckillDlqIsolationMetrics(
            SeckillDlqIsolationMessageMapper mapper,
            MeterRegistry registry,
            Clock clock) {
        this.mapper = mapper;
        this.clock = clock;
        register(registry, "pending", SeckillTerminalDlqIsolationConsumer.STATUS_PENDING);
        register(registry, "quarantined", SeckillTerminalDlqIsolationConsumer.STATUS_QUARANTINED);
        register(registry, "replaying", "REPLAYING");
        register(registry, "replay_failed", "REPLAY_FAILED");
    }

    private void register(MeterRegistry registry, String tag, String status) {
        Gauge.builder(BACKLOG_METRIC, this, metrics -> metrics.readBacklog(status))
                .description("Current isolated second-level seckill DLQ messages")
                .tag("status", tag)
                .register(registry);
        Gauge.builder(OLDEST_AGE_METRIC, this, metrics -> metrics.readOldestAge(status))
                .description("Age in seconds of the oldest isolated second-level seckill DLQ message")
                .tag("status", tag)
                .register(registry);
    }

    private double readBacklog(String status) {
        try {
            Long count = mapper.countByStatus(status);
            return count == null ? 0D : count.doubleValue();
        } catch (RuntimeException ignored) {
            return Double.NaN;
        }
    }

    private double readOldestAge(String status) {
        try {
            LocalDateTime oldest = mapper.oldestStoreTimeByStatus(status);
            if (oldest == null) return 0D;
            return Math.max(0L, Duration.between(oldest, LocalDateTime.now(clock)).toSeconds());
        } catch (RuntimeException ignored) {
            return Double.NaN;
        }
    }
}
