package com.foodorder.gateway.metrics;

import com.foodorder.gateway.config.GatewayClusterRateLimitProperties;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Map;

@Component
public class GatewayClusterRateLimitMetrics {
    public static final String DECISIONS_METRIC = "foodorder.gateway.cluster.rate.limit.decisions";
    public static final String ALLOWED = "allowed";
    /**
     * 拒绝按维度分开记。合成一个 {@code rejected} 的话，值班看到集群限流在拒人却不知道该调
     * 哪个额度：route 总量打满是容量问题，单用户/单 IP 打满通常是一个调用方在刷，处置完全不同。
     */
    public static final String REJECTED_ROUTE = "rejected_route";
    public static final String REJECTED_USER = "rejected_user";
    public static final String REJECTED_IP = "rejected_ip";
    public static final String UNAVAILABLE_FAIL_CLOSED = "unavailable_fail_closed";
    public static final String UNAVAILABLE_LOCAL_FALLBACK = "unavailable_local_fallback";
    /**
     * 「依赖抖动」和「限流器自己坏了」分开记。两者的流量处置一样（写 503、安全读回退本机），
     * 所以从流量上看不出区别；但抖动会自愈、该查 Redis，故障不会自愈、该查我们刚发的改动。
     * 合成一个的后果是告警把值班指向一个完全健康的 Redis，而写入口正在永久 503。
     */
    public static final String FAULTED_FAIL_CLOSED = "faulted_fail_closed";
    public static final String FAULTED_LOCAL_FALLBACK = "faulted_local_fallback";

    private static final String[] OUTCOMES = {
            ALLOWED, REJECTED_ROUTE, REJECTED_USER, REJECTED_IP,
            UNAVAILABLE_FAIL_CLOSED, UNAVAILABLE_LOCAL_FALLBACK,
            FAULTED_FAIL_CLOSED, FAULTED_LOCAL_FALLBACK
    };

    private final Map<String, Counter> counters;

    public GatewayClusterRateLimitMetrics(MeterRegistry meterRegistry) {
        Map<String, Counter> registered = new HashMap<>();
        for (String routeId : GatewayClusterRateLimitProperties.MANAGED_ROUTE_IDS) {
            for (String outcome : OUTCOMES) {
                registered.put(key(routeId, outcome), Counter.builder(DECISIONS_METRIC)
                        .description("Gateway shared cluster rate-limit decisions")
                        .tag("resource", routeId)
                        .tag("outcome", outcome)
                        .register(meterRegistry));
            }
        }
        this.counters = Map.copyOf(registered);
    }

    public void increment(String routeId, String outcome) {
        Counter counter = counters.get(key(routeId, outcome));
        if (counter != null) {
            counter.increment();
        }
    }

    private static String key(String routeId, String outcome) {
        return routeId + '\n' + outcome;
    }
}
