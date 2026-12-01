package com.foodorder.gateway.config;

import com.foodorder.common.constant.SecurityConstants;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.util.StringUtils;
import org.springframework.web.server.WebFilter;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Set;

/**
 * 网关自身 Actuator 端点的鉴权边界：{@code health} / {@code info} 公开，其余一律要
 * {@code X-Monitoring-Token}。
 *
 * <p><strong>为什么不是按 {@code /actuator/prometheus} 精确匹配。</strong>暴露哪些端点由运维
 * 用 {@code GATEWAY_MANAGEMENT_ENDPOINTS_EXPOSURE} 决定（默认只有 {@code health,info}），
 * 而这个过滤器原来只认那一条路径。也就是说运维一旦按需要加上 {@code refresh}、{@code env}、
 * {@code configprops} 或 {@code *}，新端点就直接**裸奔在 9000 端口上**——而 {@code env} 会
 * 回显整个 Environment（JWT_SECRET、Redis 口令、29 个内部令牌都在里面），{@code refresh}
 * 是个能改运行时配置的 POST。安全默认应该是「白名单公开、其余要令牌」，不是「点名一条要令牌、
 * 其余公开」：前者加端点时最坏情况是多要一个令牌，后者加端点时最坏情况是泄露全部凭据。</p>
 *
 * <p>属性名和环境变量仍叫 {@code prometheus-token}：它已经写进 {@code .env.gateway.example}、
 * CI 和 Prometheus 抓取配置，改名要同步四处且对安全性没有增益。名字窄于用途，注释在此说明。</p>
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.REACTIVE)
@EnableConfigurationProperties(GatewayManagementProperties.class)
public class GatewayManagementEndpointSecurityConfig {
    private static final int MIN_TOKEN_LENGTH = 32;

    /**
     * 无需令牌的端点。{@code health} 要给编排系统和负载均衡探活，{@code info} 只有构建信息。
     *
     * <p>不含 {@code /actuator} 本身那张链接索引表：它不含凭据，但也没有任何一个探活器需要它，
     * 而它恰好会把「这台网关开了哪些端点」告诉外面。</p>
     */
    private static final Set<String> PUBLIC_ENDPOINT_IDS = Set.of("health", "info");

    @Bean
    WebFilter gatewayManagementEndpointAuthFilter(
            GatewayManagementProperties properties,
            @Value("${management.endpoints.web.base-path:/actuator}") String basePath
    ) {
        String normalizedBasePath = normalizeBasePath(basePath);
        return (exchange, chain) -> {
            String path = exchange.getRequest().getPath().value();
            if (!isManagementPath(normalizedBasePath, path) || isPublicEndpoint(normalizedBasePath, path)) {
                return chain.filter(exchange);
            }
            String provided = exchange.getRequest().getHeaders()
                    .getFirst(SecurityConstants.MONITORING_TOKEN_HEADER);
            if (matches(provided, properties.getPrometheusToken())) {
                return chain.filter(exchange);
            }
            exchange.getResponse().setStatusCode(HttpStatus.FORBIDDEN);
            return exchange.getResponse().setComplete();
        };
    }

    /**
     * 基路径可配（{@code management.endpoints.web.base-path}），写死 {@code /actuator} 会在有人
     * 改它时把整个过滤器变成空转——而那正好是「端点搬到别处了所以更安全」的错觉最强的时候。
     */
    private static String normalizeBasePath(String basePath) {
        String trimmed = basePath == null ? "" : basePath.trim();
        if (trimmed.isEmpty() || "/".equals(trimmed)) {
            // base-path 设成根意味着端点直接挂在 /health、/env 上。此时无法用前缀区分管理面和
            // 业务面，只能逐个端点判断，所以返回空串让下面按 "/<id>" 匹配。
            return "";
        }
        String withLeadingSlash = trimmed.startsWith("/") ? trimmed : "/" + trimmed;
        return withLeadingSlash.endsWith("/")
                ? withLeadingSlash.substring(0, withLeadingSlash.length() - 1)
                : withLeadingSlash;
    }

    private static boolean isManagementPath(String basePath, String path) {
        if (basePath.isEmpty()) {
            // 端点挂在根上时无法只看前缀，交给下面的 endpointId 判断；这里放行到那一步。
            return true;
        }
        return path.equals(basePath) || path.startsWith(basePath + "/");
    }

    /**
     * 按**端点 id** 判断而不是按整条路径相等：{@code /actuator/health/readiness} 这类子路径
     * （Kubernetes 的 readiness/liveness 组）必须和 {@code /actuator/health} 一样公开，
     * 否则探活会在加了组之后集体 403。反过来 {@code /actuator/healthz} 不能因为前缀像就放过，
     * 所以取「下一个 {@code /} 之前的完整段」比对，不用 {@code startsWith}。
     */
    private static boolean isPublicEndpoint(String basePath, String path) {
        String remainder = path.substring(basePath.length());
        if (remainder.startsWith("/")) {
            remainder = remainder.substring(1);
        }
        if (remainder.isEmpty()) {
            return false;
        }
        int slash = remainder.indexOf('/');
        String endpointId = slash < 0 ? remainder : remainder.substring(0, slash);
        return PUBLIC_ENDPOINT_IDS.contains(endpointId);
    }

    /**
     * 只要暴露了 {@code health}/{@code info} 之外的任何端点就要求强令牌，而不是只在
     * {@code prometheus} 出现时才要求：过滤器现在守着全部非公开端点，令牌就是它们唯一的凭据，
     * 缺了它等于把这些端点公开。
     */
    @Bean
    InitializingBean gatewayManagementEndpointTokenValidator(
            GatewayManagementProperties properties,
            @Value("${foodorder.gateway-auth.token:}") String gatewayToken,
            @Value("${INTERNAL_TOKEN:}") String internalToken,
            @Value("${management.endpoints.web.exposure.include:}") String exposedEndpoints
    ) {
        return () -> {
            if (!exposesGuardedEndpoint(exposedEndpoints)) {
                return;
            }
            String monitoringToken = properties.getPrometheusToken();
            requireStrongToken(monitoringToken);
            if (same(monitoringToken, gatewayToken)) {
                throw new IllegalStateException(
                        "GATEWAY_MANAGEMENT_PROMETHEUS_TOKEN 不能与 GATEWAY_TOKEN 相同"
                );
            }
            if (same(monitoringToken, internalToken)) {
                throw new IllegalStateException(
                        "GATEWAY_MANAGEMENT_PROMETHEUS_TOKEN 不能与 INTERNAL_TOKEN 相同"
                );
            }
        };
    }

    private static boolean exposesGuardedEndpoint(String exposedEndpoints) {
        if (!StringUtils.hasText(exposedEndpoints)) {
            return false;
        }
        for (String endpoint : exposedEndpoints.split(",")) {
            String normalized = endpoint.trim();
            if (normalized.isEmpty()) {
                continue;
            }
            if ("*".equals(normalized)) {
                return true;
            }
            if (!PUBLIC_ENDPOINT_IDS.contains(normalized.toLowerCase())) {
                return true;
            }
        }
        return false;
    }

    private static void requireStrongToken(String token) {
        if (!StringUtils.hasText(token)) {
            throw new IllegalStateException(
                    "GATEWAY_MANAGEMENT_PROMETHEUS_TOKEN 必须在暴露 health/info 之外的管理端点时配置"
            );
        }
        if (token.toLowerCase().contains("change-me")) {
            throw new IllegalStateException(
                    "GATEWAY_MANAGEMENT_PROMETHEUS_TOKEN 不能使用已知弱默认值"
            );
        }
        if (token.length() < MIN_TOKEN_LENGTH) {
            throw new IllegalStateException(
                    "GATEWAY_MANAGEMENT_PROMETHEUS_TOKEN 至少 32 个字符"
            );
        }
    }

    private static boolean matches(String provided, String expected) {
        return StringUtils.hasText(provided)
                && StringUtils.hasText(expected)
                && MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),
                provided.getBytes(StandardCharsets.UTF_8));
    }

    private static boolean same(String left, String right) {
        return matches(left, right);
    }
}
