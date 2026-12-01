package com.foodorder.common.constant;

public final class SecurityConstants {
    public static final String AUTHORIZATION_HEADER = "Authorization";
    public static final String BEARER_PREFIX = "Bearer ";
    public static final String USER_ID_HEADER = "X-User-Id";
    public static final String USERNAME_HEADER = "X-Username";
    public static final String USER_ROLE_HEADER = "X-Role";
    public static final String SESSION_ID_HEADER = "X-Session-Id";
    public static final String CLIENT_IP_HEADER = "X-Client-IP";
    public static final String GATEWAY_TOKEN_HEADER = "X-Gateway-Token";
    /** Dedicated credential for a protected metrics scrape endpoint. */
    public static final String MONITORING_TOKEN_HEADER = "X-Monitoring-Token";
    public static final String INTERNAL_TOKEN_HEADER = "X-Internal-Token";
    /** Authenticated caller identity paired with {@link #INTERNAL_TOKEN_HEADER}. */
    public static final String INTERNAL_CALLER_HEADER = "X-Internal-Caller";
    /**
     * 全链路 traceId 载体：网关为每个请求生成新值，服务端 TraceIdFilter 写入 MDC，
     * Feign 拦截器向下游透传。见 common 的 TraceIdFilter 与 gateway 的 RequestIdGatewayFilter。
     */
    public static final String REQUEST_ID_HEADER = "X-Request-Id";
    public static final String INTERNAL_PATH_PREFIX = "/internal/";
    public static final String TOKEN_VERSION_KEY_PREFIX = "auth:token-version:";
    /** Per-session revocation marker; its TTL only needs to cover access-token lifetime. */
    public static final String SESSION_REVOCATION_KEY_PREFIX = "auth:session-revoked:";

    private SecurityConstants() {
    }
}
