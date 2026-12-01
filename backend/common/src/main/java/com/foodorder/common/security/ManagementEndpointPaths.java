package com.foodorder.common.security;

import org.springframework.util.StringUtils;

import java.util.Set;

/**
 * Actuator 端点鉴权边界的共享判定：哪些路径属于管理面、哪些端点公开、暴露清单是否需要强令牌。
 *
 * <p><strong>为什么安全默认是「白名单公开、其余要令牌」。</strong>暴露哪些端点由运维用
 * {@code <SERVICE>_MANAGEMENT_ENDPOINTS_EXPOSURE} 决定（默认只有 {@code health,info}）。
 * 原来各服务的过滤器只精确匹配 {@code /actuator/prometheus} 一条路径，于是运维一旦按需要加上
 * {@code env}、{@code refresh}、{@code configprops} 或 {@code *}，新端点就**裸奔在管理端口上**——
 * 而 {@code env} 会回显整个 Environment（JWT_SECRET、Redis 口令、29 个内部令牌都在里面），
 * {@code refresh} 是个能改运行时配置的 POST。两种默认的最坏情况不对称：白名单公开时加端点最坏
 * 是多要一个令牌，点名一条要令牌时加端点最坏是泄露全部凭据。
 *
 * <p>这份逻辑抽到 common 是因为 5 个服务（gateway 用 reactive {@code WebFilter}，
 * ai-chat/payment/notification/seckill 用 servlet {@code MappedInterceptor}）判定口径必须一致；
 * 各自复制一份的话，某一处漏改就是一个静默的裸奔端点。网关那份实现见
 * {@code GatewayManagementEndpointSecurityConfig}，行为与此处一致。
 */
public final class ManagementEndpointPaths {
    /**
     * 无需令牌的端点。{@code health} 要给编排系统和负载均衡探活，{@code info} 只有构建信息。
     *
     * <p>不含 {@code /actuator} 本身那张链接索引表：它不含凭据，但也没有任何一个探活器需要它，
     * 而它恰好会把「这个实例开了哪些端点」告诉外面。
     */
    public static final Set<String> PUBLIC_ENDPOINT_IDS = Set.of("health", "info");

    private ManagementEndpointPaths() {
    }

    /**
     * 基路径可配（{@code management.endpoints.web.base-path}），写死 {@code /actuator} 会在有人
     * 改它时把整个过滤器变成空转——而那正好是「端点搬到别处了所以更安全」的错觉最强的时候。
     *
     * <p>base-path 设成根（{@code /}）意味着端点直接挂在 {@code /health}、{@code /env} 上。
     * 此时无法用前缀区分管理面和业务面，返回空串让调用方按 {@code "/<id>"} 逐个端点判断。
     */
    public static String normalizeBasePath(String basePath) {
        String trimmed = basePath == null ? "" : basePath.trim();
        if (trimmed.isEmpty() || "/".equals(trimmed)) {
            return "";
        }
        String withLeadingSlash = trimmed.startsWith("/") ? trimmed : "/" + trimmed;
        return withLeadingSlash.endsWith("/")
                ? withLeadingSlash.substring(0, withLeadingSlash.length() - 1)
                : withLeadingSlash;
    }

    /** 路径是否落在管理面。base-path 为空（挂在根上）时一律交给 {@link #isPublicEndpoint} 逐个判断。 */
    public static boolean isManagementPath(String basePath, String path) {
        if (basePath == null || basePath.isEmpty()) {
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
    public static boolean isPublicEndpoint(String basePath, String path) {
        String remainder = basePath == null || basePath.isEmpty()
                ? path
                : path.substring(basePath.length());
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
     * 暴露清单里是否有 {@code health}/{@code info} 之外的端点。启动期据此要求强令牌——
     * 而不是只在 {@code prometheus} 出现时才要求：过滤器守着全部非公开端点，令牌是它们唯一的
     * 凭据，缺了它等于把这些端点公开。
     */
    public static boolean exposesGuardedEndpoint(String exposedEndpoints) {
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

    /**
     * servlet 侧 {@code MappedInterceptor} 的注册模式：基路径本身 + 其下全部子路径。
     * base-path 挂在根上时退化成 {@code /**}，由拦截器内部按端点 id 放行公开端点。
     */
    public static String[] interceptorPatterns(String normalizedBasePath) {
        if (normalizedBasePath == null || normalizedBasePath.isEmpty()) {
            return new String[]{"/**"};
        }
        return new String[]{normalizedBasePath, normalizedBasePath + "/**"};
    }
}
