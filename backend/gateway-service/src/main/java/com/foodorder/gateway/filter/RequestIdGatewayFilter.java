package com.foodorder.gateway.filter;

import com.foodorder.common.constant.SecurityConstants;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.util.UUID;

/**
 * 全链路 traceId 的起点：为每个进入网关的请求生成新的 X-Request-Id 并透传给下游服务，
 * 下游（common 的 TraceIdFilter）把它写入 MDC 供日志输出，跨服务日志由此可串联。
 *
 * <p>不信任入站 X-Request-Id，一律覆盖为新 UUID：客户端可控的值若流进下游日志，
 * 等于开放日志注入（伪造换行/伪造日志行）；且自造的 ID 会与真实请求混淆排障视线。
 * set 是整值覆盖，入站值必然被丢弃，无需额外剥离。
 *
 * <p>同时把该 ID 回写到响应头，用户反馈问题时可直接给出 traceId。
 */
@Component
public class RequestIdGatewayFilter implements GlobalFilter, Ordered {
    /** 在路由过滤链内早于 JwtAuthGatewayFilter（-100）生成关联ID。 */
    static final int ORDER = -300;

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        String requestId = UUID.randomUUID().toString();
        ServerWebExchange mutated = exchange.mutate()
                .request(builder -> builder.headers(headers -> headers.set(SecurityConstants.REQUEST_ID_HEADER, requestId)))
                .build();
        // beforeCommit：转发路径上 NettyRoutingFilter 会把下游响应头 putAll 进网关响应，
        // 当场写会被覆盖；提交前才执行才是最后一手（与 SecurityHeadersGatewayFilter 同一结论）。
        mutated.getResponse().beforeCommit(() -> {
            mutated.getResponse().getHeaders().set(SecurityConstants.REQUEST_ID_HEADER, requestId);
            return Mono.empty();
        });
        return chain.filter(mutated);
    }

    @Override
    public int getOrder() {
        return ORDER;
    }
}
