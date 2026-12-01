package com.foodorder.gateway.metrics;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;

import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

public final class GatewayRateLimitMetrics {
    public static final String RATE_LIMIT_METRIC = "foodorder.gateway.rate.limit.blocks";

    private GatewayRateLimitMetrics() {
    }

    public static Counter counter(MeterRegistry registry, String resource) {
        return Counter.builder(RATE_LIMIT_METRIC)
                .description("Gateway requests rejected by local or shared rate limiting")
                .tag("resource", resource)
                .register(registry);
    }

    public static Map<String, Counter> counters(MeterRegistry registry, Set<String> resources) {
        return resources.stream().collect(Collectors.toUnmodifiableMap(
                Function.identity(),
                resource -> counter(registry, resource)
        ));
    }
}
