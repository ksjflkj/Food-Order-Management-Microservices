package com.foodorder.gateway.filter;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.foodorder.common.constant.SecurityConstants;
import com.foodorder.common.result.Result;
import com.foodorder.gateway.config.GatewayClusterRateLimitBudget;
import com.foodorder.gateway.config.GatewayClusterRateLimitBudgetSource;
import com.foodorder.gateway.config.GatewayClusterRateLimitProperties;
import com.foodorder.gateway.metrics.GatewayClusterRateLimitMetrics;
import com.foodorder.gateway.metrics.GatewayRateLimitMetrics;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.cloud.gateway.filter.RouteToRequestUrlFilter;
import org.springframework.cloud.gateway.route.Route;
import org.springframework.cloud.gateway.support.ServerWebExchangeUtils;
import org.springframework.core.Ordered;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Component
public class GatewayClusterRateLimitFilter implements GlobalFilter, Ordered {
    static final String RATE_LIMIT_RETRY_AFTER_SECONDS = "1";
    static final String UNAVAILABLE_RETRY_AFTER_SECONDS = "5";

    private static final Set<HttpMethod> SAFE_METHODS = Set.of(HttpMethod.GET, HttpMethod.HEAD, HttpMethod.OPTIONS);
    private static final String RATE_LIMIT_MESSAGE = "请求过于频繁，请稍后重试";
    private static final String UNAVAILABLE_MESSAGE = "集群限流依赖暂时不可用，请稍后重试";

    private final GatewayClusterRateLimitBudgetSource budgetSource;
    private final RedisGatewayClusterRateLimiter rateLimiter;
    private final GatewayClusterRateLimitMetrics clusterMetrics;
    private final Map<String, Counter> blockCounters;
    private final byte[] rateLimitBody;
    private final byte[] unavailableBody;
    private final int filterOrder;

    public GatewayClusterRateLimitFilter(
            GatewayClusterRateLimitBudgetSource budgetSource,
            RedisGatewayClusterRateLimiter rateLimiter,
            GatewayClusterRateLimitMetrics clusterMetrics,
            MeterRegistry meterRegistry,
            ObjectMapper objectMapper,
            @Value("${spring.cloud.sentinel.scg.order:-50}") int sentinelFilterOrder
    ) {
        this.budgetSource = budgetSource;
        this.rateLimiter = rateLimiter;
        this.clusterMetrics = clusterMetrics;
        this.blockCounters = GatewayClusterRateLimitProperties.MANAGED_ROUTE_IDS.stream()
                .collect(Collectors.toUnmodifiableMap(Function.identity(),
                        routeId -> GatewayRateLimitMetrics.counter(meterRegistry, routeId)));
        this.rateLimitBody = jsonBody(objectMapper, Result.fail(429, RATE_LIMIT_MESSAGE));
        this.unavailableBody = jsonBody(objectMapper, Result.fail(503, UNAVAILABLE_MESSAGE));
        this.filterOrder = orderAfterLocalSentinel(sentinelFilterOrder);
    }

    /**
     * 必须排在本机 Sentinel 之后。两个方向都会浪费额度，但代价不对称：本机额度是每实例
     * 独占的、命中只花一次内存判断；集群额度是所有实例共享的一份，还要一次 Redis RTT。
     * 集群在前时，被本机规则拒掉的请求已经把共享额度扣掉了——那份配额再也不会服务任何
     * 人，实际准入永远低于配置值，而且越被刷越低。反过来本机在前，被本机拒掉的请求根本
     * 不会走到 Redis：既不吃共享额度，也让限流依赖在被刷时只承担漏过本机那一小股流量，
     * 而不是全部洪峰。
     *
     * <p>取 {@code sentinelFilterOrder + 1} 而不是写死常量，是因为 Sentinel 的 order 本身可配
     * （{@code spring.cloud.sentinel.scg.order}），写死会在有人调它时静默把顺序换回来。
     */
    static int orderAfterLocalSentinel(int sentinelFilterOrder) {
        int order = sentinelFilterOrder + 1;
        if (order >= RouteToRequestUrlFilter.ROUTE_TO_URL_FILTER_ORDER) {
            throw new IllegalStateException("Cluster rate-limit filter order " + order
                    + " (spring.cloud.sentinel.scg.order + 1) must stay below route forwarding order "
                    + RouteToRequestUrlFilter.ROUTE_TO_URL_FILTER_ORDER
                    + " so the shared budget is charged before the request leaves the gateway");
        }
        return order;
    }

    /**
     * 预算快照在这里取一次，然后传给限流器。两边各自去取会在刷新的那一瞬间读到不同的快照：
     * 过滤器看到「已启用」、限流器看到「这条 route 没有正额度」，于是报一次假 FAULTED，把值班
     * 指向一个不存在的脚本故障。一次请求一份快照，这种窗口就不存在。
     */
    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        GatewayClusterRateLimitBudget budget = budgetSource.budget();
        Route route = exchange.getAttribute(ServerWebExchangeUtils.GATEWAY_ROUTE_ATTR);
        if (!budget.isEnabled() || route == null
                || !GatewayClusterRateLimitProperties.MANAGED_ROUTE_IDS.contains(route.getId())) {
            return chain.filter(exchange);
        }

        String routeId = route.getId();
        HttpHeaders headers = exchange.getRequest().getHeaders();
        String userId = trimmedOrNull(headers.getFirst(SecurityConstants.USER_ID_HEADER));
        String clientIp = trimmedOrNull(headers.getFirst(SecurityConstants.CLIENT_IP_HEADER));

        return rateLimiter.acquire(budget, routeId, userId, clientIp).flatMap(decision -> switch (decision) {
            case ALLOWED -> {
                clusterMetrics.increment(routeId, GatewayClusterRateLimitMetrics.ALLOWED);
                yield chain.filter(exchange);
            }
            case REJECTED_ROUTE, REJECTED_USER, REJECTED_IP -> {
                clusterMetrics.increment(routeId, rejectionOutcome(decision));
                blockCounters.get(routeId).increment();
                yield writeJson(exchange, HttpStatus.TOO_MANY_REQUESTS,
                        RATE_LIMIT_RETRY_AFTER_SECONDS, rateLimitBody);
            }
            case UNAVAILABLE, FAULTED -> handleUnusable(exchange, chain, routeId, decision);
        });
    }

    /**
     * 这两个头是 {@link JwtAuthGatewayFilter} 在本过滤器之前写进 exchange 的，客户端自带的同名头
     * 已经被它剥掉，所以这里可以直接采信。缺失是正常情况：匿名请求没有 {@code X-User-Id}，
     * 对应维度按「跳过」处理，不会退化成所有匿名请求共享一个桶。
     */
    private static String trimmedOrNull(String headerValue) {
        if (headerValue == null) {
            return null;
        }
        String trimmed = headerValue.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static String rejectionOutcome(RedisGatewayClusterRateLimiter.Decision decision) {
        return switch (decision) {
            case REJECTED_ROUTE -> GatewayClusterRateLimitMetrics.REJECTED_ROUTE;
            case REJECTED_USER -> GatewayClusterRateLimitMetrics.REJECTED_USER;
            case REJECTED_IP -> GatewayClusterRateLimitMetrics.REJECTED_IP;
            default -> throw new IllegalArgumentException("Not a rejection: " + decision);
        };
    }

    /**
     * 排在本机 Sentinel 之后让这里的降级名副其实：走到这一步的读请求**已经**过了本机
     * route/user/IP 规则，退回本机规则是既成事实而不是一句指望。写请求仍然 fail-closed——
     * 本机规则是每实例独立的，N 个实例合计等于 N 倍限额，资金写不接受这个放大。
     *
     * <p>「依赖抖动」和「限流器自己坏了」在这里走同一条路：故障不构成放开资金写的理由。
     * 区别只落在 outcome 标签上——但那个区别决定了值班是去查 Redis 还是去查刚发的改动，
     * 而第二类不会自己好，查错方向的代价是写入口一直 503。
     */
    private Mono<Void> handleUnusable(
            ServerWebExchange exchange,
            GatewayFilterChain chain,
            String routeId,
            RedisGatewayClusterRateLimiter.Decision decision
    ) {
        boolean faulted = decision == RedisGatewayClusterRateLimiter.Decision.FAULTED;
        if (SAFE_METHODS.contains(exchange.getRequest().getMethod())) {
            clusterMetrics.increment(routeId, faulted
                    ? GatewayClusterRateLimitMetrics.FAULTED_LOCAL_FALLBACK
                    : GatewayClusterRateLimitMetrics.UNAVAILABLE_LOCAL_FALLBACK);
            return chain.filter(exchange);
        }
        clusterMetrics.increment(routeId, faulted
                ? GatewayClusterRateLimitMetrics.FAULTED_FAIL_CLOSED
                : GatewayClusterRateLimitMetrics.UNAVAILABLE_FAIL_CLOSED);
        return writeJson(exchange, HttpStatus.SERVICE_UNAVAILABLE,
                UNAVAILABLE_RETRY_AFTER_SECONDS, unavailableBody);
    }

    private Mono<Void> writeJson(
            ServerWebExchange exchange,
            HttpStatus status,
            String retryAfter,
            byte[] bodyBytes
    ) {
        ServerHttpResponse response = exchange.getResponse();
        response.setStatusCode(status);
        response.getHeaders().setContentType(MediaType.APPLICATION_JSON);
        response.getHeaders().set(HttpHeaders.RETRY_AFTER, retryAfter);
        DataBuffer body = response.bufferFactory().wrap(bodyBytes);
        return response.writeWith(Mono.just(body));
    }

    private static byte[] jsonBody(ObjectMapper objectMapper, Result<?> result) {
        try {
            return objectMapper.writeValueAsBytes(result);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Cannot serialize gateway cluster rate-limit response", ex);
        }
    }

    @Override
    public int getOrder() {
        return filterOrder;
    }
}
