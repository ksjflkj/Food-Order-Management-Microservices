package com.foodorder.gateway.filter;

import com.foodorder.common.resilience.FoodOrderSentinelCircuitBreakerStats;
import com.foodorder.common.result.Result;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.cloud.client.circuitbreaker.ReactiveCircuitBreaker;
import org.springframework.cloud.client.circuitbreaker.ReactiveCircuitBreakerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cloud.gateway.filter.GatewayFilter;
import org.springframework.cloud.gateway.filter.factory.AbstractGatewayFilterFactory;
import org.springframework.cloud.gateway.support.ServerWebExchangeUtils;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.util.Assert;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;
import reactor.netty.Connection;

import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Route-local Sentinel circuit breaker for ordinary non-streaming commands.
 *
 * <p>The gateway Sentinel flow filter runs before route filters, so a gateway
 * 429 never enters this breaker. Downstream 5xx responses and errors emitted by
 * the route chain (including connect/response timeouts) reach Sentinel and the
 * unified 503 fallback.</p>
 */
@Slf4j
@Component
public class SentinelCircuitBreakerGatewayFilterFactory
        extends AbstractGatewayFilterFactory<SentinelCircuitBreakerGatewayFilterFactory.Config> {

    static final String UNAVAILABLE_MESSAGE = "下游服务暂时不可用，请稍后重试";
    static final String RETRY_AFTER_SECONDS = "5";
    static final String FALLBACK_METRIC = "foodorder.gateway.circuit.breaker.fallbacks";

    private final ReactiveCircuitBreakerFactory<?, ?> circuitBreakerFactory;
    private final byte[] fallbackBody;
    private final MeterRegistry meterRegistry;

    @Autowired
    public SentinelCircuitBreakerGatewayFilterFactory(
            ReactiveCircuitBreakerFactory<?, ?> circuitBreakerFactory,
            ObjectMapper objectMapper,
            ObjectProvider<MeterRegistry> meterRegistryProvider
    ) {
        this(circuitBreakerFactory, objectMapper,
                meterRegistryProvider.getIfAvailable(SimpleMeterRegistry::new));
    }

    SentinelCircuitBreakerGatewayFilterFactory(
            ReactiveCircuitBreakerFactory<?, ?> circuitBreakerFactory,
            ObjectMapper objectMapper,
            MeterRegistry meterRegistry
    ) {
        super(Config.class);
        this.circuitBreakerFactory = circuitBreakerFactory;
        this.fallbackBody = serializeFallback(objectMapper);
        this.meterRegistry = meterRegistry;
    }

    SentinelCircuitBreakerGatewayFilterFactory(ReactiveCircuitBreakerFactory<?, ?> circuitBreakerFactory) {
        this(circuitBreakerFactory, new ObjectMapper(), new SimpleMeterRegistry());
    }

    @Override
    public List<String> shortcutFieldOrder() {
        return List.of("name");
    }

    @Override
    public String name() {
        return "SentinelCircuitBreaker";
    }

    @Override
    public GatewayFilter apply(Config config) {
        Assert.hasText(config.getName(), "Sentinel circuit breaker name must not be blank");
        ReactiveCircuitBreaker circuitBreaker = circuitBreakerFactory.create(config.getName());
        Counter fallbackCounter = Counter.builder(FALLBACK_METRIC)
                .description("Gateway circuit-breaker fallbacks selected for downstream unavailability")
                .tag("resource", config.getName())
                .register(meterRegistry);
        return (exchange, chain) -> {
            // Sentinel forwards a unary onNext inside its async context, then exits the Entry.
            // Emit a marker so a downstream 429 can be classified before that exit occurs.
            Mono<Boolean> protectedDownstream = circuitBreaker.run(
                    Mono.defer(() -> chain.filter(exchange))
                            .doOnSuccess(ignored -> failForDownstreamServerError(exchange))
                            .thenReturn(Boolean.TRUE),
                    throwable -> {
                        // Netty's response writer deliberately runs outside route filters, so a
                        // normal proxied response is still mutable here. Once bytes are committed,
                        // replacing the body is impossible.
                        //
                        // 已提交时直接收尾，三件事都不做：不写 503（写不进去，只会变成
                        // IllegalStateException，把下游故障翻译成网关自己的错误）、不 discard
                        // 连接（会截断已经发出去的字节）、不计 fallback 指标（没真的降级成功，
                        // 计了会让告警看到的降级次数比实际服务到的降级响应多）。
                        // 熔断统计不受影响：异常在 Entry 退出前已经被适配器记上了。
                        if (exchange.getResponse().isCommitted()) {
                            log.warn("Downstream failed after the response was committed, "
                                            + "keeping the partial response: resource={} reason={}",
                                    config.getName(), throwable.getClass().getSimpleName());
                            return Mono.just(Boolean.FALSE);
                        }
                        fallbackCounter.increment();
                        discardDownstreamResponse(exchange);
                        return unavailable(exchange.getResponse()).thenReturn(Boolean.FALSE);
                    }
            );
            return protectedDownstream
                    .doOnNext(ignored -> {
                        if (isRateLimited(exchange)) {
                            FoodOrderSentinelCircuitBreakerStats.markCurrentEntryRateLimited();
                        }
                    })
                    .then();
        };
    }

    private static boolean isRateLimited(ServerWebExchange exchange) {
        return exchange.getResponse().getStatusCode() == HttpStatus.TOO_MANY_REQUESTS;
    }

    private void failForDownstreamServerError(ServerWebExchange exchange) {
        HttpStatusCode status = exchange.getResponse().getStatusCode();
        // 这里只判「下游是不是 5xx」，不再判响应有没有提交。原来两件事挤在一个条件里：
        // 已提交就不抛，于是一条已提交的 5xx 在熔断器眼里等于一次成功——下游持续 500
        // 也永远攒不够异常数，断路器不开。而「响应还能不能换 body」是 fallback 的问题，
        // 已经挪到 fallback 里判。
        //
        // 抛出去之后由 Sentinel 的 reactor 适配器记账：SentinelReactorSubscriber.hookOnError
        // 走的是 Tracer.traceContext(t, 1, currentEntry.getAsyncContext())，显式记到本 Entry
        // 的 async context 上，不碰线程本地上下文。这一点很关键——doOnSuccess 在 transformer
        // 的上游执行，此刻线程本地的当前 Entry 是外层网关流控的那个，若在这里自己调
        // Tracer.trace()，异常会记到网关 route 资源头上，而不是这条熔断资源。
        if (status != null && status.is5xxServerError()) {
            throw new DownstreamServerErrorException(status);
        }
    }

    private Mono<Void> unavailable(ServerHttpResponse response) {
        if (response.isCommitted()) {
            return Mono.error(new IllegalStateException("Gateway response was committed before circuit fallback"));
        }
        response.setStatusCode(HttpStatus.SERVICE_UNAVAILABLE);
        response.getHeaders().setContentType(MediaType.APPLICATION_JSON);
        response.getHeaders().set(HttpHeaders.RETRY_AFTER, RETRY_AFTER_SECONDS);
        return response.writeWith(Mono.just(response.bufferFactory().wrap(fallbackBody)));
    }

    private void discardDownstreamResponse(ServerWebExchange exchange) {
        Connection connection = exchange.getAttribute(ServerWebExchangeUtils.CLIENT_RESPONSE_CONN_ATTR);
        if (connection != null) {
            connection.dispose();
        }
        ServerWebExchangeUtils.reset(exchange);
        exchange.getAttributes().remove(ServerWebExchangeUtils.CLIENT_RESPONSE_CONN_ATTR);
        exchange.getAttributes().remove(ServerWebExchangeUtils.CLIENT_RESPONSE_ATTR);
    }

    private static byte[] serializeFallback(ObjectMapper objectMapper) {
        try {
            return objectMapper.writeValueAsBytes(Result.fail(503, UNAVAILABLE_MESSAGE));
        } catch (JsonProcessingException exception) {
            return ("{\"code\":503,\"message\":\"" + UNAVAILABLE_MESSAGE + "\",\"data\":null}")
                    .getBytes(StandardCharsets.UTF_8);
        }
    }

    public static final class Config {
        private String name;

        public String getName() {
            return name;
        }

        public Config setName(String name) {
            this.name = name;
            return this;
        }
    }

    private static final class DownstreamServerErrorException extends RuntimeException {
        private DownstreamServerErrorException(HttpStatusCode status) {
            super("Downstream returned " + status.value());
        }
    }
}
