package com.foodorder.gateway.filter;

import com.foodorder.common.constant.SecurityConstants;
import com.foodorder.common.security.GatewayTokenValidator;
import com.foodorder.common.security.JwtSecretValidator;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.PathContainer;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.util.pattern.PathPattern;
import org.springframework.web.util.pattern.PathPatternParser;
import reactor.core.publisher.Mono;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;

import javax.crypto.SecretKey;

@Component
@Slf4j
public class JwtAuthGatewayFilter implements GlobalFilter, Ordered {

    public static final int FILTER_ORDER = -100;

    private static final PathPattern SSE_STREAM_PATH = PathPatternParser.defaultInstance.parse("/api/notifications/stream");
    private static final String SSE_TOKEN_QUERY_PARAM = "access_token";
    private static final PathPattern SYSTEM_HEALTH_PATH = PathPatternParser.defaultInstance.parse("/api/public/system/health");
    private static final List<PathPattern> PUBLIC_PATHS = List.of("/api/auth/**", "/actuator/**", "/static/**")
            .stream().map(PathPatternParser.defaultInstance::parse).toList();
    private static final List<PathPattern> PUBLIC_GET_PATHS = List.of("/api/user/merchant/**", "/api/review/merchant/**")
            .stream().map(PathPatternParser.defaultInstance::parse).toList();

    /**
     * Redis 读版本的命令超时。取 300ms 是因为这条读在**每个**带 token 的请求上，
     * 属于全站延迟的下限；本地/同机房 Redis 的 GET 是亚毫秒级，300ms 已经是「明显不对」。
     *
     * <p>没有这个超时才是原缺陷里更狠的一半：Lettuce 默认命令超时 60s，
     * Redis 若是**卡住**而不是拒连，每个请求会挂满 60 秒才 401，顺带把网关连接耗光。
     */
    static final Duration DEFAULT_REDIS_TIMEOUT = Duration.ofMillis(300);

    /**
     * Redis 不可用时仍然拒绝的写请求路径前缀（同路径 GET/HEAD/OPTIONS 继续降级放行）。
     * <p>这些前缀覆盖凭据与资料、订单、购物车、积分、商户、聊天、资金和管理员状态变更。
     * 做成配置项是为了让业务路由增删时可以同步维护故障边界。
     */
    static final List<String> DEFAULT_SENSITIVE_PATH_PREFIXES = List.of(
            "/api/user/",
            "/api/order/",
            "/api/cart/",
            "/api/points/",
            "/api/merchant/",
            "/api/merchant-chat/",
            "/api/marketing/merchant/",
            "/api/address/",
            "/api/review/",
            "/api/notifications/",
            "/api/chat/",
            "/api/coupon/",
            "/api/upload/",
            "/api/seckill/",
            "/api/wallet/",
            "/api/payments/",
            "/api/admin/"
    );

    /**
     * 与 {@code common} 的 {@code Result} 同形。手写而不是注入 ObjectMapper：
     * 内容是常量，没有任何用户输入参与拼接，不存在转义问题。
     * 空 body 的 503 与「网关自己挂了」无法区分，所以这里必须带出可读原因。
     */
    private static final String AUTH_UNAVAILABLE_BODY =
            "{\"code\":503,\"message\":\"认证服务暂时不可用，请稍后重试\",\"data\":null}";

    private final SecretKey signKey;
    private final String gatewayToken;
    private final ReactiveStringRedisTemplate redisTemplate;
    private final Duration redisTimeout;
    private final List<PathPattern> sensitivePaths;
    private final ClientIpResolver clientIpResolver;

    @Autowired
    public JwtAuthGatewayFilter(
            @Value("${jwt.secret}") String secret,
            @Value("${foodorder.gateway-auth.token:}") String gatewayToken,
            ReactiveStringRedisTemplate redisTemplate,
            @Value("${foodorder.gateway-auth.redis-timeout-millis:300}") long redisTimeoutMillis,
            @Value("${foodorder.gateway-auth.sensitive-path-prefixes:}") String[] sensitivePathPrefixes,
            @Value("${foodorder.gateway-auth.trusted-proxy-cidrs:}") String[] trustedProxyCidrs,
            @Value("${foodorder.gateway-auth.client-ip-topology:direct}") String clientIpTopology,
            ObjectProvider<MeterRegistry> meterRegistryProvider
    ) {
        this(secret, gatewayToken, redisTemplate,
                positiveDuration(redisTimeoutMillis, "Gateway auth Redis timeout"),
                resolveSensitivePathPrefixes(sensitivePathPrefixes),
                ClientIpResolver.fromConfiguration(clientIpTopology, trustedProxyCidrs,
                        meterRegistryProvider.getIfAvailable(SimpleMeterRegistry::new)));
    }

    /**
     * 拓扑由可信网段是否为空推出，见 {@link ClientIpResolver#derivedFrom}。
     * <p>只给测试和下面的便捷构造器用：生产路径走 {@code @Autowired} 那个，因为拓扑必须是
     * 操作者显式声明的，而推导恰好绕过了「空网段是有意直连还是漏配」这个要判断的问题。
     */
    JwtAuthGatewayFilter(
            String secret,
            String gatewayToken,
            ReactiveStringRedisTemplate redisTemplate,
            long redisTimeoutMillis,
            String[] sensitivePathPrefixes,
            String[] trustedProxyCidrs
    ) {
        this(secret, gatewayToken, redisTemplate,
                positiveDuration(redisTimeoutMillis, "Gateway auth Redis timeout"),
                resolveSensitivePathPrefixes(sensitivePathPrefixes),
                ClientIpResolver.derivedFrom(trustedProxyCidrs, new SimpleMeterRegistry()));
    }

    JwtAuthGatewayFilter(
            String secret,
            String gatewayToken,
            ReactiveStringRedisTemplate redisTemplate,
            long redisTimeoutMillis,
            String[] sensitivePathPrefixes
    ) {
        this(secret, gatewayToken, redisTemplate, redisTimeoutMillis,
                sensitivePathPrefixes, new String[0]);
    }

    JwtAuthGatewayFilter(
            String secret,
            String gatewayToken,
            ReactiveStringRedisTemplate redisTemplate,
            Duration redisTimeout,
            List<String> sensitivePathPrefixes,
            ClientIpResolver clientIpResolver
    ) {
        JwtSecretValidator.requireStrongSecret(secret);
        GatewayTokenValidator.requireStrongToken(gatewayToken);
        this.signKey = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.gatewayToken = gatewayToken;
        this.redisTemplate = redisTemplate;
        this.redisTimeout = redisTimeout;
        this.sensitivePaths = sensitivePathPrefixes.stream()
                .map(prefix -> prefix + (prefix.endsWith("/") ? "**" : "/**"))
                .map(PathPatternParser.defaultInstance::parse).toList();
        this.clientIpResolver = clientIpResolver;
    }

    JwtAuthGatewayFilter(
            String secret,
            String gatewayToken,
            ReactiveStringRedisTemplate redisTemplate,
            Duration redisTimeout,
            List<String> sensitivePathPrefixes
    ) {
        this(secret, gatewayToken, redisTemplate, redisTimeout, sensitivePathPrefixes,
                directClientIpResolver());
    }

    JwtAuthGatewayFilter(String secret, String gatewayToken, ReactiveStringRedisTemplate redisTemplate) {
        this(secret, gatewayToken, redisTemplate, DEFAULT_REDIS_TIMEOUT,
                DEFAULT_SENSITIVE_PATH_PREFIXES, directClientIpResolver());
    }

    private static ClientIpResolver directClientIpResolver() {
        return ClientIpResolver.derivedFrom(new String[0], new SimpleMeterRegistry());
    }

    JwtAuthGatewayFilter(String secret, String gatewayToken) {
        this(secret, gatewayToken, null);
    }

    private static Duration positiveDuration(long millis, String settingName) {
        if (millis <= 0) {
            throw new IllegalArgumentException(settingName + " must be greater than 0 ms");
        }
        return Duration.ofMillis(millis);
    }

    /**
     * 空配置（含只写了逗号或空白的情形）回落到代码里的默认清单。
     * <p>关键在于**不允许配成空清单**：空清单等于「Redis 一挂全站放行」，
     * 是最危险的一种配置，而它恰好也是最容易手滑配出来的（把值删空即可）。
     * 要显式全放行必须改代码，不能靠一个空字符串。
     */
    private static List<String> resolveSensitivePathPrefixes(String[] configured) {
        if (configured == null) {
            return DEFAULT_SENSITIVE_PATH_PREFIXES;
        }
        List<String> prefixes = Arrays.stream(configured)
                .filter(StringUtils::hasText)
                .map(String::trim)
                .toList();
        return prefixes.isEmpty() ? DEFAULT_SENSITIVE_PATH_PREFIXES : prefixes;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        PathContainer path = exchange.getRequest().getPath().pathWithinApplication();
        if (InternalPathRejectWebFilter.INTERNAL_PATH.matches(path)) {
            return reject(exchange, HttpStatus.FORBIDDEN);
        }

        String clientIp = clientIpResolver.resolve(exchange.getRequest());
        ServerWebExchange sanitizedExchange = addTrustedGatewayHeaders(removeUntrustedHeaders(exchange), clientIp);
        String token = getBearerToken(sanitizedExchange.getRequest());
        boolean publicPath = isPublicPath(sanitizedExchange.getRequest());
        if (token == null) {
            return publicPath ? chain.filter(sanitizedExchange) : reject(exchange, HttpStatus.UNAUTHORIZED);
        }

        Claims claims;
        try {
            claims = parseToken(token);
        } catch (Exception e) {
            return reject(exchange, HttpStatus.UNAUTHORIZED);
        }

        String username = claims.getSubject();
        String role = claims.get("role", String.class);
        Long userId = getUserId(claims);
        String sessionId = getSessionId(claims);
        if (!publicPath && ("GUEST".equals(role) || username == null || role == null || userId == null)) {
            return reject(exchange, HttpStatus.UNAUTHORIZED);
        }

        return checkTokenVersion(userId, claims)
                .flatMap(outcome -> {
                    if (outcome == VersionCheck.REVOKED) {
                        return reject(sanitizedExchange, HttpStatus.UNAUTHORIZED);
                    }
                    if (outcome == VersionCheck.UNAVAILABLE) {
                        // 分级降级：读不到吊销状态时，敏感写请求拒绝，其余放行。
                        // 放行的代价是被盗 token 在故障窗口内可用（JWT 有效期 24h），
                        // 所以状态变更 fail-closed，只读请求仍可服务。
                        HttpMethod method = sanitizedExchange.getRequest().getMethod();
                        if (isSensitiveRequest(method, path)) {
                            log.warn("token 版本不可读，敏感写请求按不可用处理，userId={}, method={}, path={}",
                                    userId, method, path);
                            return authUnavailable(exchange);
                        }
                        log.warn("token 版本不可读，请求降级放行（吊销校验在本次请求缺失），userId={}, method={}, path={}",
                                userId, method, path);
                    }
                    return checkSessionRevocation(userId, sessionId)
                            .flatMap(sessionOutcome -> {
                                if (sessionOutcome == VersionCheck.REVOKED) {
                                    return reject(sanitizedExchange, HttpStatus.UNAUTHORIZED);
                                }
                                if (sessionOutcome == VersionCheck.UNAVAILABLE) {
                                    HttpMethod method = sanitizedExchange.getRequest().getMethod();
                                    if (isSensitiveRequest(method, path)) {
                                        log.warn("session 吊销状态不可读，敏感写请求按不可用处理，userId={}, sessionId={}, method={}, path={}",
                                                userId, sessionId, method, path);
                                        return authUnavailable(exchange);
                                    }
                                    log.warn("session 吊销状态不可读，请求降级放行，userId={}, sessionId={}, method={}, path={}",
                                            userId, sessionId, method, path);
                                }
                                ServerWebExchange authenticatedExchange = sanitizedExchange.mutate()
                                        .request(request -> request.headers(headers -> {
                                            if (userId != null) {
                                                headers.set(SecurityConstants.USER_ID_HEADER, String.valueOf(userId));
                                            }
                                            if (username != null) {
                                                headers.set(SecurityConstants.USERNAME_HEADER, username);
                                            }
                                            if (role != null) {
                                                headers.set(SecurityConstants.USER_ROLE_HEADER, role);
                                            }
                                            if (sessionId != null) {
                                                headers.set(SecurityConstants.SESSION_ID_HEADER, sessionId);
                                            }
                                        }))
                                        .build();
                                return chain.filter(authenticatedExchange);
                            });
                });
    }

    @Override
    public int getOrder() {
        return FILTER_ORDER;
    }

    private Claims parseToken(String token) {
        return Jwts.parser()
                .verifyWith(signKey)
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }

    private Long getUserId(Claims claims) {
        Object value = claims.get("userId");
        if (value instanceof Number number) {
            return number.longValue();
        }
        if (value instanceof String text) {
            try {
                return Long.parseLong(text);
            } catch (NumberFormatException e) {
                return null;
            }
        }
        return null;
    }

    private String getSessionId(Claims claims) {
        String sessionId = claims.get("sid", String.class);
        if (sessionId == null || sessionId.isBlank() || sessionId.length() > 128
                || sessionId.indexOf(':') >= 0) {
            return null;
        }
        return sessionId;
    }

    /**
     * 吊销校验的三种结果。原实现是 {@code Mono<Boolean>}，把「已吊销」和「读不到」
     * 压成同一个 {@code false}——正是 P2-36 的病根：调用方无从分辨，只能一律 401。
     */
    private enum VersionCheck {
        /** 版本一致，token 有效。 */
        VALID,
        /** 版本不一致，token 已被吊销，必须 401。 */
        REVOKED,
        /** 读不到吊销状态（Redis 故障/超时），由调用方按路径敏感度决定放行还是 503。 */
        UNAVAILABLE
    }

    /**
     * Read the authoritative version for every request, including legacy tokens
     * without sid. A local cache would delay password and role revocation.
     */
    private Mono<VersionCheck> checkTokenVersion(Long userId, Claims claims) {
        if (userId == null || redisTemplate == null) {
            return Mono.just(VersionCheck.VALID);
        }
        long tokenVersion = getLongClaim(claims, "tokenVersion", 0L);
        return redisTemplate.opsForValue()
                .get(SecurityConstants.TOKEN_VERSION_KEY_PREFIX + userId)
                .timeout(redisTimeout)
                // 键不存在是正常的（该用户从未被吊销过），按 0 处理。
                // 放在 timeout 之后只是读起来更顺；两种顺序等价——空完成是终止信号，
                // 会直接穿过 timeout，不会被它当成超时。
                .defaultIfEmpty("0")
                .map(raw -> {
                    long currentVersion = parseVersion(raw);
                    if (currentVersion < 0) {
                        log.error("token 版本值非法，按认证状态不可用处理，userId={}", userId);
                        return VersionCheck.UNAVAILABLE;
                    }
                    return tokenVersion == currentVersion ? VersionCheck.VALID : VersionCheck.REVOKED;
                })
                .onErrorResume(error -> {
                    log.warn("读取 token 版本失败，userId={}, reason={}", userId, error.toString());
                    return Mono.just(VersionCheck.UNAVAILABLE);
                });
    }

    private Mono<VersionCheck> checkSessionRevocation(Long userId, String sessionId) {
        if (userId == null || sessionId == null || redisTemplate == null) {
            return Mono.just(VersionCheck.VALID);
        }
        String key = SecurityConstants.SESSION_REVOCATION_KEY_PREFIX + userId + ":" + sessionId;
        return redisTemplate.opsForValue()
                .get(key)
                .timeout(redisTimeout)
                .defaultIfEmpty("")
                .map(value -> "1".equals(value) ? VersionCheck.REVOKED : VersionCheck.VALID)
                .onErrorResume(error -> {
                    log.warn("读取 session 吊销状态失败，userId={}, sessionId={}, reason={}",
                            userId, sessionId, error.toString());
                    return Mono.just(VersionCheck.UNAVAILABLE);
                });
    }

    private boolean isSensitiveRequest(HttpMethod method, PathContainer path) {
        if (HttpMethod.GET.equals(method) || HttpMethod.HEAD.equals(method) || HttpMethod.OPTIONS.equals(method)) {
            return false;
        }
        return sensitivePaths.stream().anyMatch(pattern -> pattern.matches(path));
    }

    private long getLongClaim(Claims claims, String name, long defaultValue) {
        Object value = claims.get(name);
        if (value instanceof Number number) {
            return number.longValue();
        }
        if (value instanceof String text) {
            try {
                return Long.parseLong(text);
            } catch (NumberFormatException e) {
                return defaultValue;
            }
        }
        return defaultValue;
    }

    private long parseVersion(String value) {
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException e) {
            return -1L;
        }
    }

    private String getBearerToken(ServerHttpRequest request) {
        String authorization = request.getHeaders().getFirst(SecurityConstants.AUTHORIZATION_HEADER);
        if (authorization != null && authorization.startsWith(SecurityConstants.BEARER_PREFIX)) {
            return authorization.substring(SecurityConstants.BEARER_PREFIX.length());
        }
        // 浏览器 EventSource 无法设置 Authorization 头，故仅对 SSE 长连接端点允许从 query 取 token。
        // 严格限定到该路径，避免 token 出现在其余接口的 URL/访问日志中扩大暴露面。
        if (isSseStreamPath(request)) {
            String queryToken = request.getQueryParams().getFirst(SSE_TOKEN_QUERY_PARAM);
            if (StringUtils.hasText(queryToken)) {
                return queryToken;
            }
        }
        return null;
    }

    private boolean isSseStreamPath(ServerHttpRequest request) {
        return SSE_STREAM_PATH.matches(request.getPath().pathWithinApplication());
    }

    private ServerWebExchange removeUntrustedHeaders(ServerWebExchange exchange) {
        ServerHttpRequest request = exchange.getRequest().mutate()
                .headers(headers -> {
                    headers.remove(SecurityConstants.USER_ID_HEADER);
                    headers.remove(SecurityConstants.USERNAME_HEADER);
                    headers.remove(SecurityConstants.USER_ROLE_HEADER);
                    headers.remove(SecurityConstants.SESSION_ID_HEADER);
                    headers.remove(SecurityConstants.CLIENT_IP_HEADER);
                    headers.remove(SecurityConstants.GATEWAY_TOKEN_HEADER);
                    headers.remove(SecurityConstants.INTERNAL_TOKEN_HEADER);
                    headers.remove(SecurityConstants.INTERNAL_CALLER_HEADER);
                    headers.remove(SecurityConstants.MONITORING_TOKEN_HEADER);
                    headers.remove("Forwarded");
                    headers.remove("X-Forwarded-For");
                    headers.remove("X-Real-IP");
                })
                .build();
        return exchange.mutate().request(request).build();
    }

    private ServerWebExchange addTrustedGatewayHeaders(ServerWebExchange exchange, String clientIp) {
        ServerHttpRequest request = exchange.getRequest().mutate()
                .headers(headers -> {
                    if (StringUtils.hasText(gatewayToken)) {
                        headers.set(SecurityConstants.GATEWAY_TOKEN_HEADER, gatewayToken);
                    }
                    if (StringUtils.hasText(clientIp)) {
                        headers.set(SecurityConstants.CLIENT_IP_HEADER, clientIp);
                    }
                })
                .build();
        return exchange.mutate().request(request).build();
    }

    private boolean isPublicPath(ServerHttpRequest request) {
        if (HttpMethod.OPTIONS.equals(request.getMethod())) {
            return true;
        }

        PathContainer path = request.getPath().pathWithinApplication();
        // /api/user/merchant/ 限 GET：该前缀当前只有浏览接口；不限方法的话，将来在此前缀下
        // 新增任何 POST/PUT 都会自动免鉴权裸奔（审查报告 L-2），与 review 前缀写法对齐。
        return PUBLIC_PATHS.stream().anyMatch(pattern -> pattern.matches(path))
                || (HttpMethod.GET.equals(request.getMethod())
                    && (SYSTEM_HEALTH_PATH.matches(path)
                        || PUBLIC_GET_PATHS.stream().anyMatch(pattern -> pattern.matches(path))));
    }

    private Mono<Void> reject(ServerWebExchange exchange, HttpStatus status) {
        exchange.getResponse().setStatusCode(status);
        return exchange.getResponse().setComplete();
    }

    /**
     * 503 + {@code Retry-After}，而不是 401。
     * <p>401 会让前端把用户踢到登录页，而此时登录本身也不可用（auth-user-service 侧
     * 读不到版本就不签发新 token），用户只会在登录页反复失败。503 才是真实语义：
     * 凭证没问题，是认证依赖暂时不可用。
     */
    private Mono<Void> authUnavailable(ServerWebExchange exchange) {
        ServerHttpResponse response = exchange.getResponse();
        response.setStatusCode(HttpStatus.SERVICE_UNAVAILABLE);
        response.getHeaders().setContentType(MediaType.APPLICATION_JSON);
        response.getHeaders().set(HttpHeaders.RETRY_AFTER, "5");
        DataBuffer body = response.bufferFactory()
                .wrap(AUTH_UNAVAILABLE_BODY.getBytes(StandardCharsets.UTF_8));
        return response.writeWith(Mono.just(body));
    }
}
