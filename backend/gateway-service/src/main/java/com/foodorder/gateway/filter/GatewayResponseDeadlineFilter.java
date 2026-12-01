package com.foodorder.gateway.filter;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.foodorder.common.result.Result;
import com.foodorder.gateway.config.GatewayResponseDeadlineProperties;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.cloud.gateway.filter.NettyWriteResponseFilter;
import org.springframework.cloud.gateway.route.Route;
import org.springframework.cloud.gateway.support.ServerWebExchangeUtils;
import org.springframework.core.Ordered;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;
import reactor.netty.Connection;

import java.time.Duration;

/**
 * 给非流式路由加一条「从进网关到响应体写完」的总时限。
 *
 * <p>为什么不能靠 {@code spring.cloud.gateway.server.webflux.httpclient.response-timeout}：那个值在
 * reactor-netty 里是一个 {@code ReadTimeoutHandler}，读到字节就重置，管的是读空闲。
 * 下游每 29 秒吐一个字节，30 秒的 response-timeout 一辈子不触发。而且它只看网关到下游
 * 那一段，慢读客户端把响应体的写背压住时它也不响——{@code server:} 下又没配任何空闲
 * 超时，于是一条连接能被客户端单方面无限期占住。占住的是 fixed 池里的一个位置。</p>
 *
 * <p>顺序上有一个硬约束：必须排在 {@link NettyWriteResponseFilter}（{@code -1}）**外面**。
 * 响应体的写是它做的，而它是 GlobalFilter；route 级过滤器都排在它里面，所以任何
 * route 过滤器（包括路由熔断器）拿到的 {@code chain.filter(exchange)} 都不含写响应体这一段，
 * 在那里加 timeout 只能覆盖「等下游响应头」。这也意味着超时**不进路由熔断统计**——
 * 熔断器在更里面，它那次调用早就成功返回了。要让持续超时开断路器，靠的是
 * response-timeout 触发的 5xx，不是这里。</p>
 *
 * <p>另一头排在本机 Sentinel 和集群限流之后（{@code order + 2}）：被限流拒掉的请求
 * 不该计入时限，也不该因为 Redis 抖一下就变成 504。</p>
 */
@Slf4j
@Component
public class GatewayResponseDeadlineFilter implements GlobalFilter, Ordered {
    static final String DEADLINE_METRIC = "foodorder.gateway.response.deadline.exceeded";
    static final String TIMEOUT_MESSAGE = "请求处理超时，请稍后重试";
    static final String RETRY_AFTER_SECONDS = "5";

    private final GatewayResponseDeadlineProperties properties;
    private final MeterRegistry meterRegistry;
    private final byte[] timeoutBody;
    private final int filterOrder;

    public GatewayResponseDeadlineFilter(
            GatewayResponseDeadlineProperties properties,
            MeterRegistry meterRegistry,
            ObjectMapper objectMapper,
            @Value("${spring.cloud.sentinel.scg.order:-50}") int sentinelFilterOrder
    ) {
        this.properties = properties;
        this.meterRegistry = meterRegistry;
        this.timeoutBody = jsonBody(objectMapper);
        this.filterOrder = orderInsideRateLimiting(sentinelFilterOrder);
    }

    /**
     * 取 {@code sentinelFilterOrder + 2}：+1 是集群限流那一层（见
     * {@link GatewayClusterRateLimitFilter#orderAfterLocalSentinel}），这里再往里一格。
     * 不写死常量的理由和那边一样——Sentinel 的 order 可配，写死会在有人调它时静默换序。
     *
     * <p>校验只有一条，但是关键的一条：必须严格小于 {@code NettyWriteResponseFilter} 的
     * 顺序。越过那条线，超时就只覆盖「等响应头」，慢读客户端和涓流下游照样占着连接，
     * 而且不会有任何报错告诉你这件事——所以在启动期挡掉。
     */
    static int orderInsideRateLimiting(int sentinelFilterOrder) {
        int order = sentinelFilterOrder + 2;
        if (order >= NettyWriteResponseFilter.WRITE_RESPONSE_FILTER_ORDER) {
            throw new IllegalStateException("Gateway response deadline filter order " + order
                    + " (spring.cloud.sentinel.scg.order + 2) must stay below the response write order "
                    + NettyWriteResponseFilter.WRITE_RESPONSE_FILTER_ORDER
                    + " so the deadline covers writing the response body, not just awaiting headers");
        }
        return order;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        Route route = exchange.getAttribute(ServerWebExchangeUtils.GATEWAY_ROUTE_ATTR);
        Duration deadline = properties.deadlineFor(route == null ? null : route.getId());
        if (deadline.isZero()) {
            return chain.filter(exchange);
        }
        String routeId = route.getId();
        // 用带兜底的 timeout 而不是让 TimeoutException 抛出去：抛出去要在别处 onErrorResume
        // 里按类型认回来，而那层会连下游自己的错误一起接住，两种故障就混成一个响应了。
        return chain.filter(exchange)
                .timeout(deadline, Mono.defer(() -> onDeadlineExceeded(exchange, routeId, deadline)));
    }

    private Mono<Void> onDeadlineExceeded(ServerWebExchange exchange, String routeId, Duration deadline) {
        boolean committed = exchange.getResponse().isCommitted();
        counter(routeId, committed).increment();
        // 已提交的响应只能截断，不能改写：写 503/504 会变成 IllegalStateException，
        // 把「超时」翻译成网关自己的错误。截断本身是这里想要的效果——把一条已经吐了一半
        // 就再也不动的响应了断，连接才收得回来。客户端看到的是不完整的 body，
        // 这是超时唯一诚实的表现形式。
        if (committed) {
            log.warn("Response deadline exceeded after the response was committed, "
                            + "truncating it: route={} deadline={}",
                    routeId, deadline);
            discardDownstreamResponse(exchange);
            return Mono.empty();
        }
        log.warn("Response deadline exceeded before any bytes were written: route={} deadline={}",
                routeId, deadline);
        discardDownstreamResponse(exchange);
        return writeTimeout(exchange.getResponse());
    }

    /**
     * committed 标签不是可有可无的细节：两种超时的处置完全不同。未提交的那次客户端拿到
     * 一个干净的 504，值班看的是下游为什么慢；已提交的那次客户端拿到半截 body，
     * 通常意味着下游涓流或者客户端慢读，要查的是连接池和对端。
     */
    private Counter counter(String routeId, boolean committed) {
        return Counter.builder(DEADLINE_METRIC)
                .description("Requests cut off by the gateway total response deadline")
                .tag("route", routeId)
                .tag("committed", Boolean.toString(committed))
                .register(meterRegistry);
    }

    private Mono<Void> writeTimeout(ServerHttpResponse response) {
        response.setStatusCode(HttpStatus.GATEWAY_TIMEOUT);
        response.getHeaders().setContentType(MediaType.APPLICATION_JSON);
        response.getHeaders().set(HttpHeaders.RETRY_AFTER, RETRY_AFTER_SECONDS);
        return response.writeWith(Mono.just(response.bufferFactory().wrap(timeoutBody)));
    }

    /**
     * 不 dispose 下游连接的话，超时只是让网关这一侧不再等，下游那条连接还挂在池子里——
     * 而占住连接正是这条时限要解决的问题。
     */
    private void discardDownstreamResponse(ServerWebExchange exchange) {
        Connection connection = exchange.getAttribute(ServerWebExchangeUtils.CLIENT_RESPONSE_CONN_ATTR);
        if (connection != null) {
            connection.dispose();
        }
        exchange.getAttributes().remove(ServerWebExchangeUtils.CLIENT_RESPONSE_CONN_ATTR);
        exchange.getAttributes().remove(ServerWebExchangeUtils.CLIENT_RESPONSE_ATTR);
    }

    private static byte[] jsonBody(ObjectMapper objectMapper) {
        try {
            return objectMapper.writeValueAsBytes(Result.fail(504, TIMEOUT_MESSAGE));
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Cannot serialize gateway response deadline body", ex);
        }
    }

    @Override
    public int getOrder() {
        return filterOrder;
    }
}
