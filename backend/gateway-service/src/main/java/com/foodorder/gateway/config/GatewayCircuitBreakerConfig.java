package com.foodorder.gateway.config;

import com.alibaba.cloud.circuitbreaker.sentinel.ReactiveSentinelCircuitBreakerFactory;
import com.alibaba.cloud.circuitbreaker.sentinel.SentinelConfigBuilder;
import com.alibaba.csp.sentinel.slots.block.RuleConstant;
import com.alibaba.csp.sentinel.slots.block.degrade.DegradeRule;
import org.springframework.cloud.client.circuitbreaker.Customizer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;
import java.util.Map;

/**
 * Installs one Sentinel breaker resource per high-cost gateway command route,
 * plus one per streaming route. The resources are deliberately independent: a
 * failing payment dependency must not open the order, upload, AI, or
 * notification route, and a long-lived SSE stream must not open the command
 * route that happens to target the same service.
 */
@Configuration(proxyBeanMethods = false)
public class GatewayCircuitBreakerConfig {
    // Sentinel opens when errorCount is strictly greater than count, so 4 means
    // the fifth technical failure opens the resource.
    static final int DEFAULT_EXCEPTION_COUNT = 4;
    static final int DEFAULT_SLOW_CALL_THRESHOLD_MILLIS = 2_000;
    static final double DEFAULT_SLOW_CALL_RATIO = 0.6d;
    static final int DEFAULT_TIME_WINDOW_SECONDS = 10;
    static final int DEFAULT_MIN_REQUEST_AMOUNT = 5;
    static final int DEFAULT_STAT_INTERVAL_MILLIS = 10_000;

    static final Map<String, String> ROUTE_RESOURCES = Map.of(
            "order-create", "gateway-breaker:order-service",
            "payment-command", "gateway-breaker:payment-service",
            "wallet-recharge", "gateway-breaker:wallet-service",
            "file-upload", "gateway-breaker:file-service",
            "ai-command", "gateway-breaker:ai-chat-service",
            "notification-command", "gateway-breaker:notification-service"
    );

    /**
     * 两条 SSE 流式路由的熔断资源。它们**必须**和上面命令路由的资源分开，而且**只装异常数规则**。
     *
     * <p>网关熔断的 entry 和 Sentinel 流控一样横跨整条流（见
     * {@link SseRateLimitConfig} 的说明），所以一条健康的 30 分钟流量出来的 RT 是
     * 一百八十万毫秒。慢调用阈值 {@value #DEFAULT_SLOW_CALL_THRESHOLD_MILLIS} 毫秒、比例
     * {@value #DEFAULT_SLOW_CALL_RATIO}、最小请求数 {@value #DEFAULT_MIN_REQUEST_AMOUNT}
     * ——五条正常的流就足以把资源打开。如果再复用
     * {@code gateway-breaker:notification-service}，被熔断的会是同一个资源上的
     * `notification-command`：用户只要开着通知页面，下单回执接口就被自己的长连接熔断了。</p>
     *
     * <p>异常数规则在 SSE 上是干净的：客户端主动断开走 onCancel（Sentinel 不计异常），
     * 下游正常收尾走 onComplete，只有下游真的报错或连不上才走 onError 计一次。</p>
     */
    static final Map<String, String> STREAMING_ROUTE_RESOURCES = Map.of(
            SseRateLimitConfig.NOTIFICATION_STREAM_ROUTE_ID, "gateway-breaker:notification-sse",
            SseRateLimitConfig.AI_STREAM_ROUTE_ID, "gateway-breaker:ai-chat-sse"
    );

    private final int exceptionCount;
    private final int slowCallThresholdMillis;
    private final double slowCallRatio;
    private final int timeWindowSeconds;
    private final int minRequestAmount;
    private final int statIntervalMillis;

    public GatewayCircuitBreakerConfig(
            @Value(
                    "${foodorder.gateway.breaker.exception-count:" + DEFAULT_EXCEPTION_COUNT + "}") int exceptionCount,
            @Value(
                    "${foodorder.gateway.breaker.slow-call-threshold-ms:" + DEFAULT_SLOW_CALL_THRESHOLD_MILLIS + "}")
            int slowCallThresholdMillis,
            @Value(
                    "${foodorder.gateway.breaker.slow-call-ratio:" + DEFAULT_SLOW_CALL_RATIO + "}") double slowCallRatio,
            @Value(
                    "${foodorder.gateway.breaker.time-window-seconds:" + DEFAULT_TIME_WINDOW_SECONDS + "}")
            int timeWindowSeconds,
            @Value(
                    "${foodorder.gateway.breaker.min-request-amount:" + DEFAULT_MIN_REQUEST_AMOUNT + "}")
            int minRequestAmount,
            @Value(
                    "${foodorder.gateway.breaker.stat-interval-ms:" + DEFAULT_STAT_INTERVAL_MILLIS + "}")
            int statIntervalMillis
    ) {
        validate(exceptionCount, slowCallThresholdMillis, slowCallRatio,
                timeWindowSeconds, minRequestAmount, statIntervalMillis);
        this.exceptionCount = exceptionCount;
        this.slowCallThresholdMillis = slowCallThresholdMillis;
        this.slowCallRatio = slowCallRatio;
        this.timeWindowSeconds = timeWindowSeconds;
        this.minRequestAmount = minRequestAmount;
        this.statIntervalMillis = statIntervalMillis;
    }

    @Bean
    Customizer<ReactiveSentinelCircuitBreakerFactory> gatewayCircuitBreakerCustomizer() {
        return factory -> {
            ROUTE_RESOURCES.values().forEach(resource ->
                    factory.configure(builder -> configure(builder, resource), resource));
            STREAMING_ROUTE_RESOURCES.values().forEach(resource ->
                    factory.configure(builder -> configureStreaming(builder, resource), resource));
        };
    }

    private void configure(SentinelConfigBuilder builder, String resource) {
        builder.resourceName(resource)
                .rules(List.of(exceptionRule(resource), slowCallRule(resource)));
    }

    /** 流式资源只装异常数规则，理由见 {@link #STREAMING_ROUTE_RESOURCES}。 */
    private void configureStreaming(SentinelConfigBuilder builder, String resource) {
        builder.resourceName(resource)
                .rules(List.of(exceptionRule(resource)));
    }

    DegradeRule exceptionRule(String resource) {
        return new DegradeRule(resource)
                .setGrade(RuleConstant.DEGRADE_GRADE_EXCEPTION_COUNT)
                .setCount(exceptionCount)
                .setTimeWindow(timeWindowSeconds)
                .setMinRequestAmount(minRequestAmount)
                .setStatIntervalMs(statIntervalMillis);
    }

    DegradeRule slowCallRule(String resource) {
        return new DegradeRule(resource)
                .setGrade(RuleConstant.DEGRADE_GRADE_RT)
                .setCount(slowCallThresholdMillis)
                .setSlowRatioThreshold(slowCallRatio)
                .setTimeWindow(timeWindowSeconds)
                .setMinRequestAmount(minRequestAmount)
                .setStatIntervalMs(statIntervalMillis);
    }

    static void validate(
            int exceptionCount,
            int slowCallThresholdMillis,
            double slowCallRatio,
            int timeWindowSeconds,
            int minRequestAmount,
            int statIntervalMillis
    ) {
        if (exceptionCount <= 0) {
            throw new IllegalStateException("foodorder.gateway.breaker.exception-count must be greater than 0");
        }
        if (slowCallThresholdMillis <= 0) {
            throw new IllegalStateException(
                    "foodorder.gateway.breaker.slow-call-threshold-ms must be greater than 0");
        }
        if (!Double.isFinite(slowCallRatio) || slowCallRatio <= 0 || slowCallRatio > 1) {
            throw new IllegalStateException(
                    "foodorder.gateway.breaker.slow-call-ratio must be greater than 0 and no greater than 1");
        }
        if (timeWindowSeconds <= 0) {
            throw new IllegalStateException("foodorder.gateway.breaker.time-window-seconds must be greater than 0");
        }
        if (minRequestAmount <= 0) {
            throw new IllegalStateException("foodorder.gateway.breaker.min-request-amount must be greater than 0");
        }
        if (statIntervalMillis <= 0) {
            throw new IllegalStateException("foodorder.gateway.breaker.stat-interval-ms must be greater than 0");
        }
    }
}
