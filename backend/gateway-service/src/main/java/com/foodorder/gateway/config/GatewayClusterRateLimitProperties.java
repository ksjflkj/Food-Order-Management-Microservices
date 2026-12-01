package com.foodorder.gateway.config;

import org.springframework.beans.factory.InitializingBean;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * 集群限流配置的**绑定目标**，不是运行态判定的依据。判定读
 * {@link GatewayClusterRateLimitBudget}，由 {@link GatewayClusterRateLimitBudgetSource} 发布。
 *
 * <p>两者分开是因为刷新：{@code ConfigurationPropertiesRebinder} 的刷新方式是对同一个实例
 * 逐个调 setter 再触发校验，校验失败时 setter 已经全落地，留下一个半更新的对象。所以这个 bean
 * 被显式排除在 rebind 之外（{@code spring.cloud.refresh.never-refreshable}，由
 * {@code GatewayRefreshableConfigContractTest} 钉住），刷新时由 budget source 自己从
 * {@code Environment} 重新绑定一份新实例、校验通过才发布。也就是说**这个 bean 的字段在启动
 * 之后不再更新**，读它只会读到出厂值。
 */
@ConfigurationProperties(prefix = "foodorder.gateway.cluster-rate-limit")
public class GatewayClusterRateLimitProperties implements InitializingBean {
    public static final Set<String> MANAGED_ROUTE_IDS = Set.of(
            "auth-command",
            "order-create",
            "payment-command",
            "wallet-recharge",
            "file-upload",
            "ai-command",
            "notification-command",
            "seckill-purchase",
            "seckill-result",
            "seckill-browse",
            "seckill-merchant",
            "seckill-admin"
    );

    private boolean enabled;

    /**
     * 既是速率的分母，也是突发容忍度。限流器是漏桶：持续速率 {@code qps}，桶容量
     * {@code qps × window}（见 {@link GatewayClusterRateLimitBudget#permitsPerWindow}），
     * 额度按 {@code window / 容量}
     * 连续回流而不是到点清零。所以调大 window 不改变持续速率，只是允许攒更久的突发——
     * {@code 1s} 是「几乎不容忍突发」，{@code 10s} 是「可以攒 10 秒的量一次打出去」。
     *
     * <p>限整秒是因为 Lua 脚本按秒接这个值再换算成微秒；容量算出来的 {@code Math.multiplyExact}
     * 也顺手挡住了配一个荒谬的大 window 导致的溢出。
     */
    private Duration window = Duration.ofSeconds(1);
    private Duration redisTimeout = Duration.ofMillis(300);
    private String keyPrefix = "foodorder:gateway:cluster-rate-limit";
    private Map<String, Integer> routeQps = new LinkedHashMap<>();
    private Map<String, Integer> userQps = new LinkedHashMap<>();
    private Map<String, Integer> ipQps = new LinkedHashMap<>();

    /**
     * 启动期 fail-fast。判据和运行期刷新共用 {@link GatewayClusterRateLimitBudget#validated}，
     * 不在这里另写一份——两份判据迟早会分叉成「启动时拒绝、刷新时接受」。
     */
    @Override
    public void afterPropertiesSet() {
        GatewayClusterRateLimitBudget.validated(this);
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public Duration getWindow() {
        return window;
    }

    public void setWindow(Duration window) {
        this.window = window;
    }

    public Duration getRedisTimeout() {
        return redisTimeout;
    }

    public void setRedisTimeout(Duration redisTimeout) {
        this.redisTimeout = redisTimeout;
    }

    public String getKeyPrefix() {
        return keyPrefix;
    }

    public void setKeyPrefix(String keyPrefix) {
        this.keyPrefix = keyPrefix;
    }

    public Map<String, Integer> getRouteQps() {
        return routeQps;
    }

    public void setRouteQps(Map<String, Integer> routeQps) {
        this.routeQps = routeQps == null ? new LinkedHashMap<>() : new LinkedHashMap<>(routeQps);
    }

    public Map<String, Integer> getUserQps() {
        return userQps;
    }

    public void setUserQps(Map<String, Integer> userQps) {
        this.userQps = userQps == null ? new LinkedHashMap<>() : new LinkedHashMap<>(userQps);
    }

    public Map<String, Integer> getIpQps() {
        return ipQps;
    }

    public void setIpQps(Map<String, Integer> ipQps) {
        this.ipQps = ipQps == null ? new LinkedHashMap<>() : new LinkedHashMap<>(ipQps);
    }
}
