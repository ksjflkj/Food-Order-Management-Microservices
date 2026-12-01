package com.foodorder.gateway.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;

import java.util.Arrays;

/**
 * 启动期校验带凭据 CORS 的来源配置。
 *
 * <p>refresh token 通过 HttpOnly Cookie 传递，网关因此开启了
 * {@code allow-credentials}。此时不能接受 {@code *} 或任意通配来源；否则任意匹配到的站点
 * 都可以让浏览器携带 Cookie 并读取认证接口响应。Spring Cloud Gateway 的
 * {@code allowed-origin-patterns} 不会替我们阻止这种配置，所以在应用启动时 fail-fast。</p>
 */
@Configuration(proxyBeanMethods = false)
public class GatewayCorsSecurityConfig {
    private static final String DEFAULT_SECONDARY_ORIGIN = "http://localhost:5174";

    public GatewayCorsSecurityConfig(
            @Value("${spring.cloud.gateway.server.webflux.globalcors.cors-configurations.[/**].allow-credentials:true}")
            boolean allowCredentials,
            @Value("${CORS_ALLOWED_ORIGIN_PATTERN:http://localhost:5173}") String configuredOrigin
    ) {
        if (allowCredentials) {
            validatePatterns(configuredOrigin, DEFAULT_SECONDARY_ORIGIN);
        }
    }

    static void validatePatterns(String... patterns) {
        if (patterns == null) {
            throw new IllegalStateException("CORS allowed origins must not be null when credentials are enabled");
        }
        Arrays.stream(patterns)
                .flatMap(pattern -> Arrays.stream(pattern == null ? new String[0] : pattern.split(",")))
                .map(String::trim)
                .filter(value -> !value.isEmpty())
                .forEach(value -> {
                    if (value.indexOf('*') >= 0) {
                        throw new IllegalStateException(
                                "spring.cloud.gateway.server.webflux.globalcors cannot use wildcard origins when allow-credentials=true: "
                                        + value);
                    }
                });
    }
}
