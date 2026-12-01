package com.foodorder.gateway.config;

import com.alibaba.csp.sentinel.adapter.gateway.common.SentinelGatewayConstants;
import com.alibaba.csp.sentinel.adapter.gateway.common.rule.GatewayFlowRule;
import com.alibaba.csp.sentinel.adapter.gateway.common.rule.GatewayParamFlowItem;
import com.alibaba.csp.sentinel.adapter.gateway.common.rule.GatewayRuleManager;
import com.alibaba.csp.sentinel.adapter.gateway.sc.callback.BlockRequestHandler;
import com.alibaba.csp.sentinel.adapter.gateway.sc.callback.GatewayCallbackManager;
import com.alibaba.csp.sentinel.slots.block.RuleConstant;
import com.alibaba.csp.sentinel.slots.block.flow.param.ParamFlowException;
import com.foodorder.common.constant.SecurityConstants;
import com.foodorder.common.result.Result;
import com.foodorder.gateway.filter.JwtAuthGatewayFilter;
import com.foodorder.gateway.metrics.GatewayRateLimitMetrics;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.gateway.route.Route;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.cloud.gateway.support.ServerWebExchangeUtils;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.DependsOn;
import org.springframework.core.Ordered;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.codec.HttpMessageWriter;
import org.springframework.web.reactive.function.server.HandlerStrategies;
import org.springframework.web.reactive.function.server.ServerResponse;
import org.springframework.web.reactive.result.view.ViewResolver;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Semaphore;
import java.util.stream.Collectors;

/**
 * 两条 SSE 流式路由在网关侧的准入控制。
 *
 * <p>这两条路由此前在网关上没有任何规则：没有限流、没有熔断，而且
 * {@code metadata.response-timeout: -1} 关掉了响应超时（这是对的，否则事件流会被掐断）。
 * 于是网关对「同时有多少条流挂在自己身上」既不知道也不限制。</p>
 *
 * <p><strong>为什么并发上限是这里的主角，QPS 不是。</strong>SSE 在 HTTP/1.1 上一条流
 * 独占一个下游连接，整条流的生命周期内都不归还——reactor-netty 的驱逐只遍历 IDLE 队列
 * （{@code SimpleDequePool.evictInBackground}），借出中的连接不在其中。而连接池按**下游
 * 地址**分池：`notification-sse-service` 和 `notification-command` 都是
 * {@code lb://notification-service}，同一个 notification 实例上它们共用那 500 个池位。
 * 所以真正会伤人的不是建连速率，是**同时在线的流数**：QPS 规则对一条已经建好、要挂 30
 * 分钟的流一次都不会再计数。</p>
 *
 * <p><strong>严格并发上限由原子许可保证。</strong>本类作为 GlobalFilter 在认证之后取得
 * Semaphore 许可，包住 {@code NettyWriteResponseFilter} 的整个响应体，终止或取消才归还。
 * Sentinel THREAD 规则继续保留，但其检查与加计数不是原子操作，1.8.9 首次加计数还存在
 * putIfAbsent/put 丢更新，不能单独保证硬上限。{@code SseAdmissionSpanTest} 验证真实流的
 * 占用、取消与统计丢失场景，{@code SseConcurrencyAdmissionTest} 验证并发订阅及异常释放。
 * Sentinel 的 entry 也保持在响应体之外，由启动期 filter 顺序校验保护。</p>
 *
 * <p><strong>建连速率仍然留了口子，但默认不装。</strong>route / user / IP 三个 QPS 维度
 * 默认 0，和 {@link OrdinaryRateLimitConfig} 一样等容量评审给值。并发上限挡不住「反复建连
 * 又立刻断开」这种打法：每次都占不满一个统计窗口，却会持续制造下游注册与注销。要防它得靠
 * QPS，而 QPS 的合理值取决于前端重连策略，不该由这里替运维猜。</p>
 *
 * <p>熔断在 {@link GatewayCircuitBreakerConfig} 里单独给这两条路由配了资源，且**只有
 * 异常数规则、没有慢调用规则**——原因见那个类的注释。</p>
 */
@Slf4j
@Configuration(proxyBeanMethods = false)
@DependsOn({"ordinaryRateLimitConfig", "seckillRateLimitConfig", "authRateLimitConfig"})
public class SseRateLimitConfig implements GlobalFilter, Ordered {

    static final String NOTIFICATION_STREAM_ROUTE_ID = "notification-sse-service";
    static final String AI_STREAM_ROUTE_ID = "ai-chat-sse-service";

    static final Set<String> MANAGED_ROUTE_IDS = Set.of(NOTIFICATION_STREAM_ROUTE_ID, AI_STREAM_ROUTE_ID);

    /**
     * 出厂并发上限，对齐下游各自的单实例 SSE 上限：notification 的
     * {@code NOTIFICATION_SSE_MAX_CONNECTIONS_PER_INSTANCE} 是 256，ai-chat 的
     * {@code AI_STREAM_MAX_CONCURRENT_PER_INSTANCE} 是 32。
     *
     * <p>网关配得比下游宽没有意义——多出来的流到了下游一样被拒，只是把拒绝点从网关挪到了
     * 下游，还多占一个池位。配得比下游窄则会在下游还有余量时先拒，所以取相等。</p>
     *
     * <p>这两个数是编译期常量，因为 {@link GatewayResilienceConfig} 校验连接池时要用同一份
     * 默认值：两处各写一遍字面量，改一处就会在另一处留下过时的前提。</p>
     */
    static final int DEFAULT_NOTIFICATION_MAX_CONCURRENT = 256;
    static final int DEFAULT_AI_MAX_CONCURRENT = 32;

    private static final String CONCURRENCY_MESSAGE = "当前连接数已达上限，请稍后重试";
    private static final String RATE_MESSAGE = "建立连接过于频繁，请稍后重试";
    private static final ServerResponse.Context RESPONSE_CONTEXT = new ServerResponse.Context() {
        private final HandlerStrategies strategies = HandlerStrategies.withDefaults();

        @Override
        public List<HttpMessageWriter<?>> messageWriters() {
            return strategies.messageWriters();
        }

        @Override
        public List<ViewResolver> viewResolvers() {
            return strategies.viewResolvers();
        }
    };

    private final List<StreamBudget> budgets;
    private final Map<String, Semaphore> streamPermits;
    private final Map<String, Counter> blockCounters;
    private final BlockRequestHandler blockRequestHandler;

    @Autowired
    public SseRateLimitConfig(
            @Value("${foodorder.gateway.sse-notification-max-concurrent:"
                    + DEFAULT_NOTIFICATION_MAX_CONCURRENT + "}") int notificationMaxConcurrent,
            @Value("${foodorder.gateway.sse-notification-qps:0}") int notificationQps,
            @Value("${foodorder.gateway.sse-notification-user-qps:0}") int notificationUserQps,
            @Value("${foodorder.gateway.sse-notification-ip-qps:0}") int notificationIpQps,
            @Value("${foodorder.gateway.sse-ai-max-concurrent:"
                    + DEFAULT_AI_MAX_CONCURRENT + "}") int aiMaxConcurrent,
            @Value("${foodorder.gateway.sse-ai-qps:0}") int aiQps,
            @Value("${foodorder.gateway.sse-ai-user-qps:0}") int aiUserQps,
            @Value("${foodorder.gateway.sse-ai-ip-qps:0}") int aiIpQps,
            ObjectProvider<MeterRegistry> meterRegistryProvider
    ) {
        this(List.of(
                        budget(NOTIFICATION_STREAM_ROUTE_ID, notificationMaxConcurrent,
                                notificationQps, notificationUserQps, notificationIpQps),
                        budget(AI_STREAM_ROUTE_ID, aiMaxConcurrent, aiQps, aiUserQps, aiIpQps)),
                meterRegistryProvider.getIfAvailable(SimpleMeterRegistry::new));
    }

    SseRateLimitConfig(List<StreamBudget> budgets, MeterRegistry meterRegistry) {
        this.budgets = List.copyOf(budgets);
        this.streamPermits = budgets.stream().collect(Collectors.toUnmodifiableMap(
                StreamBudget::routeId, budget -> new Semaphore(budget.maxConcurrent())));
        this.blockCounters = GatewayRateLimitMetrics.counters(meterRegistry, MANAGED_ROUTE_IDS);
        this.blockRequestHandler = buildBlockRequestHandler();
    }

    /**
     * Sentinel's THREAD check and increment are separate, and 1.8.9 can also lose
     * an increment at its initial putIfAbsent/put. Keep a strict atomic permit
     * for each live response independently of those statistical counters.
     */
    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        return Mono.defer(() -> {
            Route route = exchange.getAttribute(ServerWebExchangeUtils.GATEWAY_ROUTE_ATTR);
            Semaphore permits = route == null ? null : streamPermits.get(route.getId());
            if (permits == null) {
                return chain.filter(exchange);
            }
            if (!permits.tryAcquire()) {
                blockCounters.get(route.getId()).increment();
                return rejection(CONCURRENCY_MESSAGE)
                        .flatMap(response -> response.writeTo(exchange, RESPONSE_CONTEXT));
            }
            // defer also returns the permit when chain.filter throws synchronously.
            return Mono.defer(() -> chain.filter(exchange)).doFinally(signal -> permits.release());
        });
    }

    @Override
    public int getOrder() {
        // Authentication precedes admission; admission encloses response-body writing.
        return JwtAuthGatewayFilter.FILTER_ORDER + 1;
    }

    /**
     * 并发上限必须为正，这一条和 QPS 的「0 = 不装规则」刻意不同。
     *
     * <p>把并发上限留 0 会装出一条 {@code count=0} 的 THREAD 规则，等于拒绝所有流；而想表达
     * 「不限并发」就得填一个极大的数，那样
     * {@link GatewayResilienceConfig#validateConnectionPool} 会在启动期拒绝——因为 500 个
     * 池位兜不住无上限的长连接，这正是本项要修的漏洞。两种写法都不该悄悄通过，所以这里不接受
     * 非正数，也不提供「关掉」的开关。</p>
     */
    static StreamBudget budget(String routeId, int maxConcurrent, int routeQps, int userQps, int ipQps) {
        if (!MANAGED_ROUTE_IDS.contains(routeId)) {
            throw new IllegalArgumentException("Unknown SSE route id: " + routeId);
        }
        if (maxConcurrent <= 0) {
            throw new IllegalStateException("foodorder.gateway.sse-*-max-concurrent must be greater than 0 for "
                    + routeId + ": a zero cap rejects every stream and there is deliberately no way to disable "
                    + "the cap, because an unbounded stream count cannot be backed by a fixed connection pool");
        }
        if (routeQps < 0 || userQps < 0 || ipQps < 0) {
            throw new IllegalArgumentException("SSE gateway QPS values must not be negative for " + routeId);
        }
        if (routeQps > 0 && (userQps > routeQps || ipQps > routeQps)) {
            throw new IllegalStateException("SSE scoped QPS must not exceed the route QPS for " + routeId);
        }
        return new StreamBudget(routeId, maxConcurrent, routeQps, userQps, ipQps);
    }

    @PostConstruct
    public void initializeRules() {
        Set<GatewayFlowRule> rules = new HashSet<>(GatewayRuleManager.getRules());
        rules.removeIf(rule -> MANAGED_ROUTE_IDS.contains(rule.getResource())
                && rule.getResourceMode() == SentinelGatewayConstants.RESOURCE_MODE_ROUTE_ID);
        for (StreamBudget budget : budgets) {
            rules.add(concurrencyRule(budget.routeId(), budget.maxConcurrent()));
            if (budget.routeQps() > 0) {
                rules.add(rateRule(budget.routeId(), budget.routeQps()));
            }
            if (budget.userQps() > 0) {
                rules.add(scopedRateRule(budget.routeId(), budget.userQps(), SecurityConstants.USER_ID_HEADER));
            }
            if (budget.ipQps() > 0) {
                rules.add(scopedRateRule(budget.routeId(), budget.ipQps(), SecurityConstants.CLIENT_IP_HEADER));
            }
        }
        GatewayRuleManager.loadRules(rules);
        GatewayCallbackManager.setBlockHandler(blockRequestHandler);
        budgets.forEach(budget -> log.info(
                "SSE gateway admission route={} max-concurrent={} route-qps={} user-qps={} ip-qps={}",
                budget.routeId(), budget.maxConcurrent(), budget.routeQps(), budget.userQps(), budget.ipQps()));
    }

    /**
     * 同时在线流数的上限。grade 是 THREAD，不是 QPS。
     *
     * <p>{@code intervalSec} 对 THREAD grade 不参与判定，但
     * {@code GatewayRuleManager.isValidRule} 要求它为正，留 0 会让整条规则被静默丢弃。</p>
     */
    private GatewayFlowRule concurrencyRule(String routeId, int maxConcurrent) {
        return new GatewayFlowRule(routeId)
                .setResourceMode(SentinelGatewayConstants.RESOURCE_MODE_ROUTE_ID)
                .setGrade(RuleConstant.FLOW_GRADE_THREAD)
                .setCount(maxConcurrent)
                .setIntervalSec(1);
    }

    private GatewayFlowRule rateRule(String routeId, int qps) {
        return new GatewayFlowRule(routeId)
                .setResourceMode(SentinelGatewayConstants.RESOURCE_MODE_ROUTE_ID)
                .setGrade(RuleConstant.FLOW_GRADE_QPS)
                .setCount(qps)
                .setIntervalSec(1);
    }

    private GatewayFlowRule scopedRateRule(String routeId, int qps, String fieldName) {
        return new GatewayFlowRule(routeId)
                .setResourceMode(SentinelGatewayConstants.RESOURCE_MODE_ROUTE_ID)
                .setGrade(RuleConstant.FLOW_GRADE_QPS)
                .setCount(qps)
                .setIntervalSec(1)
                .setParamItem(new GatewayParamFlowItem()
                        .setParseStrategy(SentinelGatewayConstants.PARAM_PARSE_STRATEGY_HEADER)
                        .setFieldName(fieldName)
                        .setMatchStrategy(SentinelGatewayConstants.PARAM_MATCH_STRATEGY_EXACT));
    }

    /**
     * 只处理本类点名的两条路由，其余一律回落到已装载的处理器。{@code @DependsOn} 保证
     * ordinary / seckill / auth 三个配置类已经装好了自己的处理器，这里接在它们之后。
     */
    private BlockRequestHandler buildBlockRequestHandler() {
        BlockRequestHandler previousBlockHandler = GatewayCallbackManager.getBlockHandler();
        return (exchange, throwable) -> {
            Route route = exchange.getAttribute(ServerWebExchangeUtils.GATEWAY_ROUTE_ATTR);
            if (route == null || !MANAGED_ROUTE_IDS.contains(route.getId())) {
                return previousBlockHandler.handleRequest(exchange, throwable);
            }
            blockCounters.get(route.getId()).increment();
            return rejection(blockMessage(throwable));
        };
    }

    /**
     * 「并发满」和「建连太频」的处置完全不同——前者要看下游有多少流没断开、要不要扩实例，
     * 后者要看前端是不是在重连风暴——所以 429 的文案必须分开。
     *
     * <p>{@code ParamFlowSlot} 抛的 {@code ParamFlowException} 把命中的规则挂在异常上，
     * 从 grade 就能读出是哪一种。取不到时按建连速率说：那是更常见的一种，而且提示「稍后重试」
     * 对两种情况都不算错。</p>
     *
     * <p>注意 429 对 SSE 客户端的含义：浏览器的 {@code EventSource} 只在网络错误时自动重连，
     * 收到非 200 状态会直接 fail 掉这个连接、**不再重连**。这对并发上限是好事（没有重连风暴），
     * 但前端必须自己决定何时重建 EventSource——runbook 里记了这一条。</p>
     */
    private static String blockMessage(Throwable throwable) {
        ParamFlowException paramFlow = findParamFlowException(throwable);
        if (paramFlow != null && paramFlow.getRule() != null
                && paramFlow.getRule().getGrade() == RuleConstant.FLOW_GRADE_THREAD) {
            return CONCURRENCY_MESSAGE;
        }
        return RATE_MESSAGE;
    }

    /** 异常可能被包一层再交给处理器，所以沿 cause 链找，深度设界防自引用的坏链。 */
    private static ParamFlowException findParamFlowException(Throwable throwable) {
        Throwable current = throwable;
        for (int depth = 0; current != null && depth < 8; depth++) {
            if (current instanceof ParamFlowException paramFlow) {
                return paramFlow;
            }
            current = current.getCause() == current ? null : current.getCause();
        }
        return null;
    }

    private static Mono<ServerResponse> rejection(String message) {
        return ServerResponse.status(HttpStatus.TOO_MANY_REQUESTS)
                .header(HttpHeaders.RETRY_AFTER, "5")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(Result.fail(429, message));
    }

    /**
     * 一条 SSE 路由的准入预算。{@code maxConcurrent} 是同时在线流数（THREAD grade），
     * 三个 QPS 是建连速率（QPS grade），两者量纲不同、不可互相换算。
     */
    record StreamBudget(String routeId, int maxConcurrent, int routeQps, int userQps, int ipQps) {
    }
}
