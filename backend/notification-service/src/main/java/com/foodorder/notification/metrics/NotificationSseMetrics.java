package com.foodorder.notification.metrics;

import com.foodorder.notification.sse.SseConnectionRegistry;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.springframework.stereotype.Component;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.time.Duration;
import java.util.EnumMap;
import java.util.Map;

/** Low-cardinality metrics for the local notification SSE resource boundary. */
@Component
public class NotificationSseMetrics {
    public static final String ACTIVE_CONNECTIONS_METRIC =
            "foodorder.notification.sse.connections.active";
    public static final String CONNECTION_REJECTIONS_METRIC =
            "foodorder.notification.sse.connections.rejected";
    public static final String CONNECTION_DROPS_METRIC =
            "foodorder.notification.sse.connections.dropped";
    public static final String SEND_EXECUTOR_ACTIVE_METRIC =
            "foodorder.notification.sse.send.executor.active";
    public static final String SEND_EXECUTOR_QUEUED_METRIC =
            "foodorder.notification.sse.send.executor.queued";
    public static final String PUBLISH_FAILURES_METRIC =
            "foodorder.notification.sse.publish.failures";
    public static final String CLUSTER_LEASE_OUTCOMES_METRIC =
            "foodorder.notification.sse.cluster.lease.outcomes";
    public static final String BROADCAST_PUBLISH_OUTCOMES_METRIC =
            "foodorder.notification.sse.broadcast.publish.outcomes";
    public static final String BROADCAST_CONSUME_OUTCOMES_METRIC =
            "foodorder.notification.sse.broadcast.consume.outcomes";
    public static final String BROADCAST_RECEIVE_DELAY_METRIC =
            "foodorder.notification.sse.broadcast.receive.delay";
    public static final String BROADCAST_LISTENER_ACTIVE_METRIC =
            "foodorder.notification.sse.broadcast.listener.active";
    public static final String BROADCAST_LISTENER_QUEUED_METRIC =
            "foodorder.notification.sse.broadcast.listener.queued";

    private final MeterRegistry registry;
    private final Map<RejectionScope, Counter> rejectionCounters =
            new EnumMap<>(RejectionScope.class);
    private final Map<DropReason, Counter> dropCounters = new EnumMap<>(DropReason.class);
    private final Map<PublishFailureReason, Counter> publishFailureCounters =
            new EnumMap<>(PublishFailureReason.class);
    private final Map<ClusterLeaseOutcome, Counter> clusterLeaseOutcomeCounters =
            new EnumMap<>(ClusterLeaseOutcome.class);
    private final Map<BroadcastPublishOutcome, Counter> broadcastPublishOutcomeCounters =
            new EnumMap<>(BroadcastPublishOutcome.class);
    private final Map<BroadcastConsumeOutcome, Counter> broadcastConsumeOutcomeCounters =
            new EnumMap<>(BroadcastConsumeOutcome.class);
    private final Timer broadcastReceiveDelay;

    public NotificationSseMetrics(MeterRegistry registry) {
        this.registry = registry;
        for (RejectionScope scope : RejectionScope.values()) {
            rejectionCounters.put(scope, Counter.builder(CONNECTION_REJECTIONS_METRIC)
                    .description("Notification SSE connections rejected by admission limits")
                    .tag("scope", scope.tagValue)
                    .register(registry));
        }
        for (DropReason reason : DropReason.values()) {
            dropCounters.put(reason, Counter.builder(CONNECTION_DROPS_METRIC)
                    .description("Notification SSE connections dropped by bounded send resources")
                    .tag("reason", reason.tagValue)
                    .register(registry));
        }
        for (PublishFailureReason reason : PublishFailureReason.values()) {
            publishFailureCounters.put(reason, Counter.builder(PUBLISH_FAILURES_METRIC)
                    .description("Notification SSE Redis publish failures by fixed failure reason")
                    .tag("reason", reason.tagValue)
                    .register(registry));
        }
        for (ClusterLeaseOutcome outcome : ClusterLeaseOutcome.values()) {
            clusterLeaseOutcomeCounters.put(outcome, Counter.builder(CLUSTER_LEASE_OUTCOMES_METRIC)
                    .description("Notification SSE Redis cluster lease outcomes")
                    .tag("outcome", outcome.tagValue)
                    .register(registry));
        }
        for (BroadcastPublishOutcome outcome : BroadcastPublishOutcome.values()) {
            broadcastPublishOutcomeCounters.put(outcome, Counter.builder(BROADCAST_PUBLISH_OUTCOMES_METRIC)
                    .description("Notification SSE Redis broadcast publish outcomes")
                    .tag("outcome", outcome.tagValue)
                    .register(registry));
        }
        for (BroadcastConsumeOutcome outcome : BroadcastConsumeOutcome.values()) {
            broadcastConsumeOutcomeCounters.put(outcome, Counter.builder(BROADCAST_CONSUME_OUTCOMES_METRIC)
                    .description("Notification SSE Redis broadcast consume outcomes")
                    .tag("outcome", outcome.tagValue)
                    .register(registry));
        }
        broadcastReceiveDelay = Timer.builder(BROADCAST_RECEIVE_DELAY_METRIC)
                .description("Delay from Redis broadcast publish to local listener processing")
                .register(registry);
    }

    public void bind(SseConnectionRegistry connectionRegistry) {
        Gauge.builder(ACTIVE_CONNECTIONS_METRIC,
                        connectionRegistry, SseConnectionRegistry::instanceConnectionCount)
                .description("Current notification SSE connections on this instance")
                .register(registry);
        Gauge.builder(SEND_EXECUTOR_ACTIVE_METRIC,
                        connectionRegistry, SseConnectionRegistry::sendExecutorActiveCount)
                .description("Current active notification SSE send executor threads")
                .register(registry);
        Gauge.builder(SEND_EXECUTOR_QUEUED_METRIC,
                        connectionRegistry, SseConnectionRegistry::sendExecutorQueueSize)
                .description("Current queued notification SSE send executor tasks")
                .register(registry);
    }

    public void bindBroadcastExecutor(ThreadPoolTaskExecutor executor) {
        Gauge.builder(BROADCAST_LISTENER_ACTIVE_METRIC,
                        executor, ThreadPoolTaskExecutor::getActiveCount)
                .description("Current active notification Redis broadcast listener threads")
                .register(registry);
        Gauge.builder(BROADCAST_LISTENER_QUEUED_METRIC,
                        executor, ThreadPoolTaskExecutor::getQueueSize)
                .description("Current queued notification Redis broadcast listener tasks")
                .register(registry);
    }

    public void recordRejection(RejectionScope scope) {
        rejectionCounters.get(scope).increment();
    }

    public void recordDrop(DropReason reason) {
        dropCounters.get(reason).increment();
    }

    public void recordPublishFailure(PublishFailureReason reason) {
        publishFailureCounters.get(reason).increment();
    }

    public void recordClusterLeaseOutcome(ClusterLeaseOutcome outcome) {
        clusterLeaseOutcomeCounters.get(outcome).increment();
    }

    public void recordBroadcastPublishOutcome(BroadcastPublishOutcome outcome) {
        broadcastPublishOutcomeCounters.get(outcome).increment();
    }

    public void recordBroadcastConsumeOutcome(BroadcastConsumeOutcome outcome) {
        broadcastConsumeOutcomeCounters.get(outcome).increment();
    }

    public void recordBroadcastReceiveDelay(Duration delay) {
        broadcastReceiveDelay.record(delay);
    }

    public static NotificationSseMetrics noop() {
        return new NotificationSseMetrics(new SimpleMeterRegistry());
    }

    public enum RejectionScope {
        OWNER("owner"),
        INSTANCE("instance"),
        CLUSTER("cluster");

        private final String tagValue;

        RejectionScope(String tagValue) {
            this.tagValue = tagValue;
        }
    }

    public enum DropReason {
        EMITTER_QUEUE_FULL("emitter_queue_full"),
        EXECUTOR_REJECTED("executor_rejected"),
        SEND_FAILURE("send_failure");

        private final String tagValue;

        DropReason(String tagValue) {
            this.tagValue = tagValue;
        }
    }

    public enum PublishFailureReason {
        SERIALIZATION("serialization"),
        REDIS_PUBLISH("redis_publish");

        private final String tagValue;

        PublishFailureReason(String tagValue) {
            this.tagValue = tagValue;
        }
    }

    public enum ClusterLeaseOutcome {
        ALLOWED("allowed"),
        REJECTED("rejected"),
        UNAVAILABLE("unavailable"),
        RELEASE_FAILED("release_failed");

        private final String tagValue;

        ClusterLeaseOutcome(String tagValue) {
            this.tagValue = tagValue;
        }
    }

    public enum BroadcastPublishOutcome {
        DELIVERED("delivered"),
        UNDER_REPLICATED("under_replicated"),
        NO_SUBSCRIBER("no_subscriber"),
        SERIALIZATION_FAILED("serialization_failed"),
        REDIS_FAILED("redis_failed");

        private final String tagValue;

        BroadcastPublishOutcome(String tagValue) {
            this.tagValue = tagValue;
        }
    }

    public enum BroadcastConsumeOutcome {
        PROCESSED("processed"),
        INVALID_PAYLOAD("invalid_payload"),
        MISSING_RECEIVER("missing_receiver"),
        DISPATCH_FAILED("dispatch_failed");

        private final String tagValue;

        BroadcastConsumeOutcome(String tagValue) {
            this.tagValue = tagValue;
        }
    }
}
