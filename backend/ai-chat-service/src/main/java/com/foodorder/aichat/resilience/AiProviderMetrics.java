package com.foodorder.aichat.resilience;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.springframework.stereotype.Component;

import java.util.EnumMap;
import java.util.Map;

/** Low-cardinality metrics for provider fallback and bounded degradation paths. */
@Component
public class AiProviderMetrics {
    public static final String FALLBACKS_METRIC = "foodorder.ai.provider.fallbacks";

    private final Map<Operation, Map<Reason, Counter>> fallbackCounters =
            new EnumMap<>(Operation.class);

    public AiProviderMetrics(MeterRegistry registry) {
        for (Operation operation : Operation.values()) {
            Map<Reason, Counter> byReason = new EnumMap<>(Reason.class);
            for (Reason reason : Reason.values()) {
                byReason.put(reason, Counter.builder(FALLBACKS_METRIC)
                        .description("AI provider fallback and bounded degradation events")
                        .tag("operation", operation.tagValue)
                        .tag("reason", reason.tagValue)
                        .register(registry));
            }
            fallbackCounters.put(operation, byReason);
        }
    }

    public void recordFallback(Operation operation, Reason reason) {
        fallbackCounters.get(operation).get(reason).increment();
    }

    public static AiProviderMetrics noop() {
        return new AiProviderMetrics(new SimpleMeterRegistry());
    }

    public enum Operation {
        CHAT("chat"),
        CHAT_WITH_TOOLS("chat_with_tools"),
        STREAM("stream"),
        STREAM_WITH_TOOLS("stream_with_tools");

        private final String tagValue;

        Operation(String tagValue) {
            this.tagValue = tagValue;
        }
    }

    public enum Reason {
        PROVIDER_ERROR("provider_error"),
        PROVIDER_TIMEOUT("provider_timeout"),
        EXECUTOR_TIMEOUT("executor_timeout"),
        EXECUTOR_REJECTED("executor_rejected"),
        STREAM_IDLE_TIMEOUT("stream_idle_timeout"),
        STREAM_MAX_DURATION("stream_max_duration"),
        TOOL_ROUND_TIMEOUT("tool_round_timeout"),
        TOOL_ROUND_LIMIT("tool_round_limit"),
        CONSTRUCTION_ERROR("construction_error"),
        PROVIDER_UNAVAILABLE("provider_unavailable");

        private final String tagValue;

        Reason(String tagValue) {
            this.tagValue = tagValue;
        }
    }
}
