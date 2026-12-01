package com.foodorder.gateway.config;

import org.springframework.beans.factory.InitializingBean;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * 一次请求从进网关到响应体写完的总时限。
 *
 * <p>存在的理由是 {@code spring.cloud.gateway.server.webflux.httpclient.response-timeout} 兜不住这件事：
 * 它在 reactor-netty 里落成一个 {@code ReadTimeoutHandler}（见
 * {@code HttpClientConfig} 与 {@code HttpClientOperations} 里注册
 * {@code NettyPipeline.ResponseTimeoutHandler} 的那两处），而 {@code ReadTimeoutHandler}
 * 每次读到字节就重置计时。所以它管的是「读空闲」，不是「总时长」：下游每 29 秒吐一个字节，
 * 30 秒的 response-timeout 永远不会触发，这条连接可以一直挂着。</p>
 *
 * <p>另一半更现实：慢读客户端。响应体写出去要客户端配合收，客户端故意慢慢读就会把写操作
 * 背压住，而 reactor-netty 的 response-timeout 只看网关到下游那一段的读，管不到网关到客户端
 * 这一段的写。{@code server:} 下也没有配任何空闲超时。于是非流式路由上，一条连接能被客户端
 * 单方面无限期占住——占的是 fixed 连接池里的一个位置，池满之后新请求排队到
 * {@code acquire-timeout} 才失败。</p>
 *
 * <p>默认关闭（{@code default-deadline: 0}）。理由和 {@link OrdinaryRateLimitConfig}
 * 默认 0 是同一个：合理的时限取决于这个环境里最慢的合法请求有多慢，猜一个值等于随时可能
 * 把一次正常的大文件上传截断。开之前先按 {@code overrides} 给 file-upload 这类路由留出
 * 更宽的预算。</p>
 */
@ConfigurationProperties(prefix = "foodorder.gateway.response-deadline")
public class GatewayResponseDeadlineProperties implements InitializingBean {

    /**
     * 流式路由永不受总时限约束——SSE 的正常形态就是一直不结束。取
     * {@link GatewayCircuitBreakerConfig#STREAMING_ROUTE_RESOURCES} 的键作为唯一事实来源，
     * 避免这里再抄一份路由 id，将来加第三条流式路由时漏改。
     */
    static Set<String> streamingRouteIds() {
        return GatewayCircuitBreakerConfig.STREAMING_ROUTE_RESOURCES.keySet();
    }

    private Duration defaultDeadline = Duration.ZERO;
    private Map<String, Duration> overrides = new LinkedHashMap<>();

    /**
     * 这条路由的总时限，{@link Duration#ZERO} 表示不限。
     *
     * <p>「哪些路由不限」是策略而不是过滤器的事，所以判断放在这里：过滤器只问一个
     * Duration，不需要知道 SSE 路由 id 长什么样，也不需要自己合并默认值和覆盖值。</p>
     *
     * <p>0 在任何位置都读作「这条不限」，默认值和覆盖值一个意思。所以默认值填正数、
     * 某条路由填 0，是「全站限时但豁免这条」的正常写法。</p>
     */
    public Duration deadlineFor(String routeId) {
        if (routeId == null || streamingRouteIds().contains(routeId)) {
            return Duration.ZERO;
        }
        Duration override = overrides.get(routeId);
        return override != null ? override : defaultDeadline;
    }

    @Override
    public void afterPropertiesSet() {
        requireNonNegative(defaultDeadline, "default-deadline");
        for (Map.Entry<String, Duration> entry : overrides.entrySet()) {
            String routeId = entry.getKey();
            Duration deadline = entry.getValue();
            requireNonNegative(deadline, "overrides." + routeId);
            // 只挡正数：流式路由的时限是 0 才对，而 application.yml 里的覆盖值是
            // ${ENV:默认值} 形式，未设置环境变量时就会解析成 0。挡 0 会让「加一行占位符」
            // 本身启动不了，挡正数才是真正要拦的那个配错。
            if (!deadline.isZero() && streamingRouteIds().contains(routeId)) {
                throw new IllegalStateException(
                        "Gateway response deadline must not be set for streaming route " + routeId
                                + "; a server-sent-events stream has no bounded duration by design");
            }
        }
    }

    private static void requireNonNegative(Duration deadline, String key) {
        if (deadline == null || deadline.isNegative()) {
            throw new IllegalStateException("foodorder.gateway.response-deadline." + key
                    + " must not be negative; 0 means no deadline, but was " + deadline);
        }
    }

    public Duration getDefaultDeadline() {
        return defaultDeadline;
    }

    public void setDefaultDeadline(Duration defaultDeadline) {
        this.defaultDeadline = defaultDeadline;
    }

    public Map<String, Duration> getOverrides() {
        return overrides;
    }

    public void setOverrides(Map<String, Duration> overrides) {
        this.overrides = overrides == null ? new LinkedHashMap<>() : overrides;
    }
}
