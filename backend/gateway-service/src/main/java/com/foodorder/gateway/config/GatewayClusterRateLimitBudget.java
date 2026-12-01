package com.foodorder.gateway.config;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * 集群限流预算的**不可变快照**。所有运行态读取都走这里，配置对象本身不参与判定。
 *
 * <p>为什么必须是快照而不是直接读 {@link GatewayClusterRateLimitProperties}：
 *
 * <ul>
 *   <li>{@code ConfigurationPropertiesRebinder} 刷新配置的方式是对**同一个实例**逐个调 setter，
 *       再 {@code initializeBean} 触发校验。校验失败时 setter 已经全落地了，于是留下一个
 *       「enabled=true 但某条 route 额度是 0」的半更新对象——那正是限流器判成 FAULTED、
 *       写入口全部 503 的形状。先构造快照、校验通过才发布，配错就只是没换上，不会中途生效。</li>
 *   <li>一个请求要读 window、route/user/IP 三个额度、keyPrefix、redisTimeout 六项。逐项去读
 *       可变对象时，刷新可能插在中间，请求会拿到「新 window + 旧额度」这种从未被校验过的组合。
 *       快照按引用整体替换，一个请求只取一次，天然自洽。</li>
 * </ul>
 *
 * <p>校验逻辑集中在这里而不是留在配置类里：启动期 fail-fast 和运行期刷新必须用**同一套**判据，
 * 分成两份的话，某天只改一处就会出现「启动时拒绝、刷新时接受」的配置。
 */
public final class GatewayClusterRateLimitBudget {
    private final boolean enabled;
    private final Duration window;
    private final Duration redisTimeout;
    private final String keyPrefix;
    private final Map<String, Long> routePermits;
    private final Map<String, Long> userPermits;
    private final Map<String, Long> ipPermits;

    private GatewayClusterRateLimitBudget(GatewayClusterRateLimitProperties properties) {
        this.enabled = properties.isEnabled();
        this.window = properties.getWindow();
        this.redisTimeout = properties.getRedisTimeout();
        this.keyPrefix = properties.getKeyPrefix();
        this.routePermits = permits(properties.getRouteQps(), this.window);
        this.userPermits = permits(properties.getUserQps(), this.window);
        this.ipPermits = permits(properties.getIpQps(), this.window);
    }

    /**
     * @throws IllegalStateException 配置不合法。启动期直接让上下文起不来；刷新期由
     *         {@link GatewayClusterRateLimitBudgetSource} 捕获，保留上一份好预算。
     */
    public static GatewayClusterRateLimitBudget validated(GatewayClusterRateLimitProperties properties) {
        validate(properties);
        return new GatewayClusterRateLimitBudget(properties);
    }

    private static void validate(GatewayClusterRateLimitProperties properties) {
        Duration window = properties.getWindow();
        if (window == null || window.isZero() || window.isNegative() || window.getNano() != 0) {
            throw new IllegalStateException(
                    "Gateway cluster rate-limit window must be a positive whole number of seconds");
        }
        Duration redisTimeout = properties.getRedisTimeout();
        if (redisTimeout == null || redisTimeout.isZero() || redisTimeout.isNegative()
                || redisTimeout.compareTo(Duration.ofSeconds(5)) > 0) {
            throw new IllegalStateException(
                    "Gateway cluster rate-limit Redis timeout must be greater than 0 and no greater than 5s");
        }
        String keyPrefix = properties.getKeyPrefix();
        if (keyPrefix == null || keyPrefix.isBlank() || keyPrefix.length() > 200) {
            throw new IllegalStateException(
                    "Gateway cluster rate-limit key prefix must be between 1 and 200 characters");
        }
        validateDimension("route", properties.getRouteQps(), window);
        validateDimension("user", properties.getUserQps(), window);
        validateDimension("IP", properties.getIpQps(), window);
        if (!properties.isEnabled()) {
            return;
        }
        // 先把 route 总量全查完再查按调用方维度：MANAGED_ROUTE_IDS 是无序 Set，混在一个循环里
        // 会让「缺 route 总量」和「缺调用方维度」两种配错谁先报取决于哈希顺序。
        for (String routeId : GatewayClusterRateLimitProperties.MANAGED_ROUTE_IDS) {
            Integer qps = properties.getRouteQps().get(routeId);
            if (qps == null || qps <= 0) {
                throw new IllegalStateException(
                        "Gateway cluster rate limit is enabled but route QPS is not positive for " + routeId);
            }
        }
        for (String routeId : GatewayClusterRateLimitProperties.MANAGED_ROUTE_IDS) {
            validateCallerDimensions(properties, routeId, properties.getRouteQps().get(routeId));
        }
    }

    private static void validateDimension(String dimension, Map<String, Integer> qpsByRoute, Duration window) {
        var unknownRoutes = qpsByRoute.keySet().stream()
                .filter(routeId -> !GatewayClusterRateLimitProperties.MANAGED_ROUTE_IDS.contains(routeId))
                .collect(java.util.stream.Collectors.toSet());
        if (!unknownRoutes.isEmpty()) {
            throw new IllegalStateException("Unknown gateway cluster " + dimension
                    + " rate-limit routes: " + unknownRoutes);
        }
        qpsByRoute.forEach((routeId, qps) -> {
            if (qps == null || qps < 0) {
                throw new IllegalStateException("Gateway cluster " + dimension
                        + " QPS must not be negative for " + routeId);
            }
            if (qps > 0) {
                // 顺手挡住「配一个荒谬的大 window 或大 QPS」导致容量溢出。
                Math.multiplyExact((long) qps, window.toSeconds());
            }
        });
    }

    /**
     * 每条 route 至少要有一个「按调用方」维度。只配 route 总量时，集群化恰好没解决它本该解决
     * 的那个问题：单实例的 user 维度在 N 个网关下等于 N 倍限额，于是把总量搬到集群，却把唯一
     * 会被 N 倍放大的那一维留在本机——单个用户仍然可以吃掉整条 route 的集群预算。
     *
     * <p>要求的是 user 或 IP 二者之一，不是必须 user：匿名面（`auth-command`、`seckill-browse`）
     * 上 {@code X-User-Id} 根本不存在，强制 user 维度只会装一条永远不会计价的规则，留下
     * 「已配」的假象。这和本机兜底强制 {@code fallback-ip-qps > 0} 是同一个理由。
     */
    private static void validateCallerDimensions(
            GatewayClusterRateLimitProperties properties,
            String routeId,
            int routeQpsValue
    ) {
        int user = properties.getUserQps().getOrDefault(routeId, 0);
        int ip = properties.getIpQps().getOrDefault(routeId, 0);
        if (user <= 0 && ip <= 0) {
            throw new IllegalStateException("Gateway cluster rate limit is enabled but route " + routeId
                    + " has neither a positive user QPS nor a positive IP QPS; a route-total-only budget lets a "
                    + "single caller drain the whole shared budget, which is the amplification clustering is "
                    + "supposed to fix");
        }
        requireNotAboveRoute(routeId, "user", user, routeQpsValue);
        requireNotAboveRoute(routeId, "IP", ip, routeQpsValue);
    }

    private static void requireNotAboveRoute(String routeId, String dimension, int qps, int routeQpsValue) {
        if (qps > routeQpsValue) {
            throw new IllegalStateException("Gateway cluster " + dimension + " QPS " + qps + " for route "
                    + routeId + " must not exceed its route QPS " + routeQpsValue
                    + "; a per-caller budget above the route total can never bind");
        }
    }

    /**
     * 容量在构造期一次算完：{@code qps × window 秒数}。放到每个请求里再乘一次没有收益，而
     * 预先算好还顺手让「配置里的 QPS」和「脚本收到的容量」在快照里对上，排查时不用心算。
     */
    private static Map<String, Long> permits(Map<String, Integer> qpsByRoute, Duration window) {
        Map<String, Long> permits = new LinkedHashMap<>();
        qpsByRoute.forEach((routeId, qps) -> {
            if (qps != null && qps > 0) {
                permits.put(routeId, Math.multiplyExact((long) qps, window.toSeconds()));
            }
        });
        return Map.copyOf(permits);
    }

    public boolean isEnabled() {
        return enabled;
    }

    public Duration window() {
        return window;
    }

    public Duration redisTimeout() {
        return redisTimeout;
    }

    public String keyPrefix() {
        return keyPrefix;
    }

    /**
     * @return 漏桶容量 = {@code qps × window 秒数}，也就是允许一次打出去的最大突发量。
     *         持续速率始终是 {@code qps}：容量和 window 同比放大，均速不变。
     */
    public long permitsPerWindow(String routeId) {
        return routePermits.getOrDefault(routeId, 0L);
    }

    /** 0 表示这一维不装规则，不是「额度为 0」——调用方按「跳过该维」处理。 */
    public long userPermitsPerWindow(String routeId) {
        return userPermits.getOrDefault(routeId, 0L);
    }

    public long ipPermitsPerWindow(String routeId) {
        return ipPermits.getOrDefault(routeId, 0L);
    }

    /**
     * 刷新时用来判断「这次真的换了预算」还是「改的是别的配置」。逐字段比而不是比对象身份：
     * 每次 {@code EnvironmentChangeEvent} 都会重新绑定出一个新实例，比身份的话每次刷新都像
     * 换了预算，日志和指标就再也指不出真正的变更。
     */
    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof GatewayClusterRateLimitBudget that)) {
            return false;
        }
        return enabled == that.enabled
                && Objects.equals(window, that.window)
                && Objects.equals(redisTimeout, that.redisTimeout)
                && Objects.equals(keyPrefix, that.keyPrefix)
                && routePermits.equals(that.routePermits)
                && userPermits.equals(that.userPermits)
                && ipPermits.equals(that.ipPermits);
    }

    @Override
    public int hashCode() {
        return Objects.hash(enabled, window, redisTimeout, keyPrefix, routePermits, userPermits, ipPermits);
    }

    /**
     * 换预算时打进日志。带的是**换算后的容量**而不是配置里的 QPS：值班要对的是脚本实际拿到的
     * 数，中间那次乘法出错时，只打 QPS 是看不出来的。keyPrefix 也带上——它一改就等于换了一套
     * 全新的桶，旧额度瞬间作废，那是刷新里最容易被忽略的一项。
     */
    @Override
    public String toString() {
        return "enabled=" + enabled + " window=" + window + " redisTimeout=" + redisTimeout
                + " keyPrefix=" + keyPrefix + " routePermits=" + routePermits
                + " userPermits=" + userPermits + " ipPermits=" + ipPermits;
    }
}
