package com.foodorder.gateway.config;

import com.foodorder.gateway.filter.JwtAuthGatewayFilter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.convert.DurationStyle;
import org.springframework.cloud.gateway.filter.NettyWriteResponseFilter;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(GatewayResponseDeadlineProperties.class)
public class GatewayResilienceConfig {
    static final Duration MAX_GLOBAL_RESPONSE_TIMEOUT = Duration.ofMinutes(5);
    private static final Set<String> POOL_TYPES = Set.of("elastic", "fixed", "disabled");

    public GatewayResilienceConfig(
            @Value("${spring.cloud.sentinel.scg.order:-50}") int sentinelFilterOrder,
            @Value("${spring.cloud.gateway.server.webflux.httpclient.response-timeout:30s}") String globalResponseTimeout,
            @Value("${spring.cloud.gateway.server.webflux.httpclient.pool.type:elastic}") String poolType,
            @Value("${spring.cloud.gateway.server.webflux.httpclient.pool.max-connections:500}") int poolMaxConnections,
            @Value("${spring.cloud.gateway.server.webflux.httpclient.pool.acquire-timeout:45000}") long poolAcquireTimeoutMs,
            @Value("${foodorder.gateway.sse-notification-max-concurrent:"
                    + SseRateLimitConfig.DEFAULT_NOTIFICATION_MAX_CONCURRENT + "}")
            int notificationSseMaxConcurrent,
            @Value("${foodorder.gateway.sse-ai-max-concurrent:"
                    + SseRateLimitConfig.DEFAULT_AI_MAX_CONCURRENT + "}") int aiSseMaxConcurrent,
            GatewayResponseDeadlineProperties responseDeadline
    ) {
        validateSentinelFilterOrder(sentinelFilterOrder);
        Duration responseTimeout = parseGlobalResponseTimeout(globalResponseTimeout);
        validateGlobalResponseTimeout(responseTimeout);
        validateConnectionPool(poolType, poolMaxConnections, poolAcquireTimeoutMs, responseTimeout,
                sseConnectionCeiling(notificationSseMaxConcurrent, aiSseMaxConcurrent));
        validateResponseDeadline(responseTimeout, responseDeadline.getDefaultDeadline(),
                responseDeadline.getOverrides());
    }

    /**
     * 总时限必须**大于** response-timeout，两条都校验（默认值和每条覆盖值）。
     *
     * <p>顺序反了会把熔断器弄瞎。下游卡在「连上了但一个响应头都不发」时，
     * response-timeout 触发的 {@code ReadTimeoutException} 是从
     * {@code NettyRoutingFilter} 那个 Mono 上抛出来的，路由熔断器在更外层能接到，
     * 攒够次数就开断路器，后续请求立刻拿 503。而总时限走的是
     * {@code Mono.timeout(...)}：它 cancel 上游，Sentinel 的 reactor 适配器把 cancel
     * 当正常收尾（{@code hookOnCancel} 不记异常）。时限比 response-timeout 短，
     * 就等于每次都在下游报错之前把请求悄悄取消掉——断路器永远攒不够异常数，
     * 每一个请求都得老老实实等满整个时限。</p>
     *
     * <p>这条校验只覆盖「响应头之前」的卡死。头发出来之后的涓流由
     * {@code NettyWriteResponseFilter} 那一段承担，它在路由过滤器外面，那种卡死
     * 无论如何都进不了熔断统计——这也正是需要一条总时限的原因。</p>
     */
    static void validateResponseDeadline(Duration responseTimeout, Duration defaultDeadline,
                                         Map<String, Duration> overrides) {
        requireDeadlineAboveResponseTimeout(responseTimeout, defaultDeadline,
                "foodorder.gateway.response-deadline.default-deadline");
        for (Map.Entry<String, Duration> entry : overrides.entrySet()) {
            requireDeadlineAboveResponseTimeout(responseTimeout, entry.getValue(),
                    "foodorder.gateway.response-deadline.overrides." + entry.getKey());
        }
    }

    private static void requireDeadlineAboveResponseTimeout(Duration responseTimeout, Duration deadline, String key) {
        // 0 是「不限」，不参与比较。
        if (deadline == null || deadline.isZero()) {
            return;
        }
        if (deadline.compareTo(responseTimeout) <= 0) {
            throw new IllegalStateException(key + " must be greater than "
                    + "spring.cloud.gateway.server.webflux.httpclient.response-timeout (" + responseTimeout
                    + ") so a stalled downstream surfaces as an error the route circuit breaker can count, "
                    + "instead of a silent cancellation, but was " + deadline);
        }
    }

    /**
     * 池位必须超过的 SSE 长连接总数。取的是网关自己配的准入上限之和，不再是手抄的常量。
     *
     * <p>之前这里是硬编码的 288（notification 256 + ai 32），两个数抄自另外两个服务的
     * 环境变量。任一边调大，校验照旧通过，前提却已经是假的。现在这两个数就是
     * {@link SseRateLimitConfig} 装进 Sentinel 的那两个并发上限，同一份配置，改一处两处一起动。</p>
     *
     * <p><strong>为什么按和算而不按最大值算。</strong>连接池按下游地址分池，严格说来约束是
     * 「每个池键的 SSE 上限 &lt; 该池的 maxConnections」，而 notification 与 ai-chat 不共池，
     * 真实比较是 256 对 500 和 32 对 500，按最大值算就够。按和算是刻意从严：它不需要建模
     * 「哪几条 route 落在同一个地址上」——那份映射随 uri 改动而变，一旦漏更新，校验会在错误的
     * 前提下放行。求和永远不小于任何单个池键的需求，多算的那部分正好留给普通请求排队。</p>
     */
    static int sseConnectionCeiling(int notificationSseMaxConcurrent, int aiSseMaxConcurrent) {
        if (notificationSseMaxConcurrent <= 0 || aiSseMaxConcurrent <= 0) {
            throw new IllegalStateException("foodorder.gateway.sse-*-max-concurrent must be greater than 0, but were "
                    + notificationSseMaxConcurrent + " (notification) and " + aiSseMaxConcurrent + " (ai-chat)");
        }
        return notificationSseMaxConcurrent + aiSseMaxConcurrent;
    }

    /**
     * FIXED 池才有上限和排队超时，ELASTIC 等于没有上限，所以只在 FIXED 下校验参数，
     * 但 ELASTIC 要显式喊一声——静默无上限是最糟的状态。
     */
    static void validateConnectionPool(String poolType, int maxConnections, long acquireTimeoutMs,
                                       Duration responseTimeout, int sseConnectionCeiling) {
        if (poolType == null || poolType.isBlank()) {
            throw new IllegalStateException("spring.cloud.gateway.server.webflux.httpclient.pool.type must not be blank");
        }
        String normalizedType = poolType.trim().toLowerCase(Locale.ROOT);
        if (!POOL_TYPES.contains(normalizedType)) {
            throw new IllegalStateException("spring.cloud.gateway.server.webflux.httpclient.pool.type must be one of "
                    + POOL_TYPES + ", but was " + poolType);
        }
        if (!"fixed".equals(normalizedType)) {
            throw new IllegalStateException("spring.cloud.gateway.server.webflux.httpclient.pool.type must be fixed so downstream "
                    + "connections stay bounded; " + normalizedType + " leaves maxConnections unbounded "
                    + "(elastic) or disables pooling entirely");
        }
        if (maxConnections <= sseConnectionCeiling) {
            throw new IllegalStateException("spring.cloud.gateway.server.webflux.httpclient.pool.max-connections must be greater "
                    + "than the configured SSE connection ceiling " + sseConnectionCeiling
                    + " (sum of foodorder.gateway.sse-*-max-concurrent) so streaming routes cannot starve ordinary "
                    + "requests, but was " + maxConnections);
        }
        if (acquireTimeoutMs <= 0) {
            throw new IllegalStateException("spring.cloud.gateway.server.webflux.httpclient.pool.acquire-timeout must be greater "
                    + "than 0, but was " + acquireTimeoutMs);
        }
        // 排队超时必须明显小于响应超时，否则请求在队列里就把预算烧完，故障表现退化成一个
        // 无从归因的超时。留一半余量给「真正发出请求 + 等下游响应」。
        long maxAcquireTimeoutMs = responseTimeout.toMillis() / 2;
        if (acquireTimeoutMs > maxAcquireTimeoutMs) {
            throw new IllegalStateException("spring.cloud.gateway.server.webflux.httpclient.pool.acquire-timeout must not exceed "
                    + "half of response-timeout (" + maxAcquireTimeoutMs + "ms) so pool exhaustion surfaces as a "
                    + "pool wait instead of an opaque timeout, but was " + acquireTimeoutMs + "ms");
        }
    }

    static Duration parseGlobalResponseTimeout(String value) {
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("spring.cloud.gateway.server.webflux.httpclient.response-timeout must be a duration");
        }
        try {
            return DurationStyle.detectAndParse(value.trim());
        } catch (IllegalArgumentException ex) {
            throw new IllegalStateException("Invalid spring.cloud.gateway.server.webflux.httpclient.response-timeout: " + value, ex);
        }
    }

    /**
     * Sentinel 的网关 filter 必须夹在 JWT filter 之后、**写响应的 filter 之前**。
     *
     * <p>下界是身份：user 维度规则读 {@code X-User-Id}，那个头由
     * {@link JwtAuthGatewayFilter} 写入，排在它之前等于所有 user 维度规则拿到 null，
     * 而 Sentinel 的 {@code ParamFlowChecker} 对 null 参数直接放行。</p>
     *
     * <p><strong>上界是并发。</strong>原来的上界取的是 {@code RouteToRequestUrlFilter}
     * （order {@code 10000}），但真正要紧的是
     * {@code NettyWriteResponseFilter}（order {@code -1}）：它的 Mono 是
     * {@code chain.filter(...).then(defer(() -> writeAndFlushWith(body)))}，只在响应体写完
     * 之后才完成。Sentinel 排在它**外面**，entry 才会横跨整条 SSE 流，THREAD grade 的规则
     * 才是「同时在线流数」。配成 0..9999 之间的任何值都能通过旧的上界校验，但那时 Sentinel
     * 跑在响应写入之后，entry 在流开始前就退出了，SSE 的并发上限一条也限不住——而且不报错。</p>
     */
    static void validateSentinelFilterOrder(int order) {
        int jwtOrder = JwtAuthGatewayFilter.FILTER_ORDER;
        int writeResponseOrder = NettyWriteResponseFilter.WRITE_RESPONSE_FILTER_ORDER;
        if (order <= jwtOrder || order >= writeResponseOrder) {
            throw new IllegalStateException("spring.cloud.sentinel.scg.order must be greater than "
                    + jwtOrder + " (JWT filter, which supplies X-User-Id) and less than " + writeResponseOrder
                    + " (NettyWriteResponseFilter, so the Sentinel entry spans the response body and THREAD-grade "
                    + "rules actually cap concurrent streams), but was " + order);
        }
    }

    static void validateGlobalResponseTimeout(Duration timeout) {
        if (timeout == null || timeout.isZero() || timeout.isNegative()
                || timeout.compareTo(MAX_GLOBAL_RESPONSE_TIMEOUT) > 0) {
            throw new IllegalStateException("spring.cloud.gateway.server.webflux.httpclient.response-timeout must be greater than 0 "
                    + "and no greater than " + MAX_GLOBAL_RESPONSE_TIMEOUT + ", but was " + timeout
                    + "; route-level SSE response-timeout=-1 remains supported");
        }
    }
}
