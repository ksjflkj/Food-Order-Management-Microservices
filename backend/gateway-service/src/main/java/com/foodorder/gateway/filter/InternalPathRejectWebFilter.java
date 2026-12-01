package com.foodorder.gateway.filter;

import org.springframework.core.Ordered;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import org.springframework.web.util.pattern.PathPattern;
import org.springframework.web.util.pattern.PathPatternParser;
import reactor.core.publisher.Mono;

/**
 * Rejects internal service endpoints before route lookup.
 *
 * <p>A {@link GlobalFilter} only runs after Spring Cloud Gateway has selected a
 * route. An unknown {@code /internal/**} path would otherwise fall through to
 * the gateway's generic 404 handler, which both hides the security boundary and
 * makes the public gateway's behavior depend on whether a route happens to be
 * configured. This WebFilter runs at the WebFlux boundary so every internal
 * path is rejected consistently.</p>
 */
@Component
public class InternalPathRejectWebFilter implements WebFilter, Ordered {
    static final int FILTER_ORDER = Ordered.HIGHEST_PRECEDENCE;
    static final PathPattern INTERNAL_PATH = PathPatternParser.defaultInstance.parse("/internal/**");

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        if (INTERNAL_PATH.matches(exchange.getRequest().getPath().pathWithinApplication())) {
            exchange.getResponse().setStatusCode(HttpStatus.FORBIDDEN);
            return exchange.getResponse().setComplete();
        }
        return chain.filter(exchange);
    }

    @Override
    public int getOrder() {
        return FILTER_ORDER;
    }
}
