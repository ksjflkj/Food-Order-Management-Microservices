package com.foodorder.aichat.resilience;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.springframework.stereotype.Component;

import java.util.EnumMap;
import java.util.Map;

/** Low-cardinality metrics for the local AI stream admission boundary. */
@Component
public class AiStreamMetrics {
    public static final String ACTIVE_STREAMS_METRIC = "foodorder.ai.streams.active";
    public static final String ADMISSION_REJECTIONS_METRIC = "foodorder.ai.streams.admission.rejected";
    public static final String CLUSTER_LEASE_OUTCOMES_METRIC =
            "foodorder.ai.streams.cluster.lease";

    private final MeterRegistry registry;
    private final Map<RejectionScope, Counter> rejectionCounters =
            new EnumMap<>(RejectionScope.class);
    private final Map<ClusterLeaseOutcome, Counter> clusterLeaseCounters =
            new EnumMap<>(ClusterLeaseOutcome.class);

    public AiStreamMetrics(MeterRegistry registry) {
        this.registry = registry;
        for (RejectionScope scope : RejectionScope.values()) {
            rejectionCounters.put(scope, Counter.builder(ADMISSION_REJECTIONS_METRIC)
                    .description("AI streams rejected by admission limits")
                    .tag("scope", scope.tagValue)
                    .register(registry));
        }
        for (ClusterLeaseOutcome outcome : ClusterLeaseOutcome.values()) {
            clusterLeaseCounters.put(outcome, Counter.builder(CLUSTER_LEASE_OUTCOMES_METRIC)
                    .description("AI stream shared cluster lease outcomes")
                    .tag("outcome", outcome.tagValue)
                    .register(registry));
        }
    }

    public void bind(AiStreamConcurrencyRegistry registry) {
        Gauge.builder(ACTIVE_STREAMS_METRIC, registry, AiStreamConcurrencyRegistry::activeInstanceCount)
                .description("Current AI streams admitted on this instance")
                .register(this.registry);
    }

    public void recordAdmissionRejection(RejectionScope scope) {
        rejectionCounters.get(scope).increment();
    }

    public void recordClusterLeaseOutcome(ClusterLeaseOutcome outcome) {
        clusterLeaseCounters.get(outcome).increment();
    }

    public static AiStreamMetrics noop() {
        return new AiStreamMetrics(new SimpleMeterRegistry());
    }

    public enum RejectionScope {
        INSTANCE("instance"),
        USER("user"),
        IP("ip"),
        CLUSTER("cluster");

        private final String tagValue;

        RejectionScope(String tagValue) {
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
}
