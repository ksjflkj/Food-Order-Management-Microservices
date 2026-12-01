package com.foodorder.gateway.config;

import com.alibaba.csp.sentinel.adapter.gateway.common.SentinelGatewayConstants;
import com.alibaba.csp.sentinel.adapter.gateway.common.rule.GatewayFlowRule;
import com.alibaba.csp.sentinel.adapter.gateway.common.rule.GatewayParamFlowItem;
import com.alibaba.csp.sentinel.adapter.gateway.common.rule.GatewayRuleManager;
import com.alibaba.csp.sentinel.adapter.gateway.sc.callback.BlockRequestHandler;
import com.alibaba.csp.sentinel.adapter.gateway.sc.callback.GatewayCallbackManager;
import com.alibaba.csp.sentinel.slots.block.RuleConstant;
import com.foodorder.common.constant.SecurityConstants;
import com.foodorder.common.result.Result;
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
import org.springframework.cloud.gateway.route.RouteDefinition;
import org.springframework.cloud.gateway.route.RouteDefinitionLocator;
import org.springframework.cloud.gateway.support.ServerWebExchangeUtils;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.DependsOn;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.reactive.function.server.ServerResponse;

import java.time.Duration;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * Blanket abuse backstop for every gateway route that no reviewed budget covers.
 *
 * <p>{@link OrdinaryRateLimitConfig}、{@link SeckillRateLimitConfig}、
 * {@link AuthRateLimitConfig} 和 {@link SseRateLimitConfig} 一共点名 14 条路由；
 * {@code application.yml} 里其余的路由一条 Sentinel 规则都没有。本类从活的路由表里补上那些
 * 空位，这样往 {@code application.yml} 里加一条路由不会静默造出一个无计量的入口。</p>
 *
 * <p>规则只补「该路由该维度当前没有任何规则」的空位，已评审过的预算永远优先：兜底
 * 不会放宽、收紧或替换任何一条已存在的规则。但它**会**给已配路由补上空着的维度——
 * 「有一条规则」不等于「设过防」，只配 route 总量的路由挡不住单个用户独吞整条预算，
 * 只配 user 维度的匿名路由（`X-User-Id` 不存在）一次都挡不住。见
 * {@link #uncoveredDimensions}。</p>
 *
 * <p><strong>IP 维度是这里的主力，不是可选项。</strong>Sentinel 的
 * {@code ParamFlowChecker} 对 {@code null} 参数值直接放行，而
 * {@code X-User-Id} 只在鉴权成功后才由 {@link com.foodorder.gateway.filter.JwtAuthGatewayFilter}
 * 写入。也就是说 user 维度在登录、注册、匿名浏览这些**最需要防刷的**路由上是
 * 静默空转的；只有网关对每个请求都设置的 {@code X-Client-IP} 能覆盖它们。</p>
 */
@Slf4j
@Configuration(proxyBeanMethods = false)
@DependsOn({"ordinaryRateLimitConfig", "seckillRateLimitConfig", "authRateLimitConfig", "sseRateLimitConfig"})
public class FallbackRateLimitConfig {

    private static final String RATE_LIMIT_MESSAGE = "请求过于频繁，请稍后重试";
    private static final String FALLBACK_METRIC_RESOURCE_PREFIX = "fallback:";
    private static final Duration ROUTE_LOOKUP_TIMEOUT = Duration.ofSeconds(10);

    private final int userQps;
    private final int ipQps;
    private final int routeQps;
    private final boolean enabled;
    private final MeterRegistry meterRegistry;
    private final ObjectProvider<RouteDefinitionLocator> routeDefinitionLocatorProvider;
    private final Map<String, Counter> blockCounters = new ConcurrentHashMap<>();

    /**
     * 进来时一条规则都没有、因此完全由本类设防的路由。部分补齐的路由不在这里：它自带评审过的
     * 预算，429 该记在它自己的固定序列上。
     */
    private volatile Set<String> ownedRouteIds = Set.of();

    @Autowired
    public FallbackRateLimitConfig(
            @Value("${foodorder.gateway.fallback-rate-limit-enabled:false}") boolean enabled,
            @Value("${foodorder.gateway.fallback-user-qps:0}") int userQps,
            @Value("${foodorder.gateway.fallback-ip-qps:0}") int ipQps,
            @Value("${foodorder.gateway.fallback-route-qps:0}") int routeQps,
            ObjectProvider<MeterRegistry> meterRegistryProvider,
            ObjectProvider<RouteDefinitionLocator> routeDefinitionLocatorProvider
    ) {
        this(enabled, userQps, ipQps, routeQps,
                meterRegistryProvider.getIfAvailable(SimpleMeterRegistry::new),
                routeDefinitionLocatorProvider);
    }

    FallbackRateLimitConfig(
            boolean enabled,
            int userQps,
            int ipQps,
            int routeQps,
            MeterRegistry meterRegistry,
            ObjectProvider<RouteDefinitionLocator> routeDefinitionLocatorProvider
    ) {
        validateBudgets(enabled, userQps, ipQps, routeQps);
        this.enabled = enabled;
        this.userQps = userQps;
        this.ipQps = ipQps;
        this.routeQps = routeQps;
        this.meterRegistry = meterRegistry;
        this.routeDefinitionLocatorProvider = routeDefinitionLocatorProvider;
    }

    static void validateBudgets(boolean enabled, int userQps, int ipQps, int routeQps) {
        if (userQps < 0 || ipQps < 0 || routeQps < 0) {
            throw new IllegalArgumentException("Fallback gateway QPS values must not be negative");
        }
        if (!enabled) {
            return;
        }
        // 打开兜底却把 IP 维度留 0，等于只保护了已登录用户，匿名刷登录/注册/浏览完全没挡住，
        // 而运维会以为「兜底已开」。这种假安全比明确关闭更危险，所以直接拒绝启动。
        if (ipQps <= 0) {
            throw new IllegalStateException("foodorder.gateway.fallback-ip-qps must be greater than 0 when the "
                    + "fallback backstop is enabled: X-User-Id is absent on public routes and Sentinel passes null "
                    + "parameters, so a user-only fallback silently protects nothing on anonymous surfaces");
        }
        if (routeQps > 0 && (userQps > routeQps || ipQps > routeQps)) {
            throw new IllegalStateException("Fallback scoped QPS must not exceed fallback route QPS");
        }
    }

    @PostConstruct
    public void initializeRules() {
        if (!enabled) {
            return;
        }
        Set<GatewayFlowRule> reviewedRules = new HashSet<>(GatewayRuleManager.getRules());
        Map<String, Set<Dimension>> gaps = uncoveredDimensions(reviewedRules);
        if (gaps.isEmpty()) {
            return;
        }
        Set<GatewayFlowRule> rules = new HashSet<>(reviewedRules);

        for (Map.Entry<String, Set<Dimension>> gap : gaps.entrySet()) {
            String routeId = gap.getKey();
            for (Dimension dimension : gap.getValue()) {
                rules.add(switch (dimension) {
                    case ROUTE -> baseRule(routeId, routeQps);
                    case USER -> scopedRule(routeId, userQps, SecurityConstants.USER_ID_HEADER);
                    case IP -> scopedRule(routeId, ipQps, SecurityConstants.CLIENT_IP_HEADER);
                });
            }
        }

        // 只把「进来时三维全空」的路由记成自己的：那些路由上的 429 全部出自本类的规则。部分
        // 补齐的路由本来就有评审过的预算，它的 429 继续记在自己那条固定序列上，别让兜底把评审
        // 过的命中量搬到 fallback: 名下——blockHandler 拿不到「是哪条规则拒的」，只能按路由归属。
        this.ownedRouteIds = gaps.keySet().stream()
                .filter(routeId -> !hasAnyRule(reviewedRules, routeId))
                .collect(Collectors.toUnmodifiableSet());
        for (String routeId : ownedRouteIds) {
            blockCounters.computeIfAbsent(routeId, id -> GatewayRateLimitMetrics.counter(
                    meterRegistry, FALLBACK_METRIC_RESOURCE_PREFIX + id));
        }
        logInstalledRules(gaps);

        GatewayRuleManager.loadRules(rules);
        // 在已装载的处理器之后接上：本类只处理自己兜底的路由，其余一律回落到前一个处理器。
        // @DependsOn 保证 ordinary / seckill 已经装好了自己的处理器。
        BlockRequestHandler previousBlockHandler = GatewayCallbackManager.getBlockHandler();
        GatewayCallbackManager.setBlockHandler((exchange, throwable) -> {
            Route route = exchange.getAttribute(ServerWebExchangeUtils.GATEWAY_ROUTE_ATTR);
            if (route == null || !ownedRouteIds.contains(route.getId())) {
                return previousBlockHandler.handleRequest(exchange, throwable);
            }
            blockCounters.get(route.getId()).increment();
            return ServerResponse.status(HttpStatus.TOO_MANY_REQUESTS)
                    .header(HttpHeaders.RETRY_AFTER, "1")
                    .contentType(MediaType.APPLICATION_JSON)
                    .bodyValue(Result.fail(429, RATE_LIMIT_MESSAGE));
        });
    }

    /**
     * 从活的路由表里逐维度找空位。不硬编码名单是刻意的：application.yml 里新增一条路由
     * 就自动被兜住，靠人维护名单迟早漏。
     *
     * <p><strong>判定必须按「路由 × 维度」，不能按路由。</strong>「这条路由有规则」和
     * 「这条路由每个维度都有规则」差着一整类漏洞：`ORDINARY_ORDER_CREATE_QPS=100` 配上
     * user QPS 0（默认值，`ordinary-budget-required` 默认关，所以这是能配出来的），
     * route 总量装了、user 维度空着——按路由判定会认为它「已评审」而整条跳过，于是单个
     * 用户可以独吞 100 QPS，正是限流要防的事。反过来更隐蔽：只配了 user 维度的匿名路由
     * （`X-User-Id` 不存在，Sentinel 对 null 参数直接放行）连一次都拦不住，却因为
     * 「有规则」而拿不到唯一能生效的 IP 维度。</p>
     *
     * <p>只报本类真的能补的维度：某维度的兜底 QPS 是 0 时报出来也没用，调用方只会拿它去
     * 装一条 count=0 的规则（等于全拒）。</p>
     */
    Map<String, Set<Dimension>> uncoveredDimensions(Set<GatewayFlowRule> existingRules) {
        Map<String, Set<Dimension>> gaps = new LinkedHashMap<>();
        for (String routeId : declaredRouteIds()) {
            Set<Dimension> missing = new LinkedHashSet<>();
            if (routeQps > 0 && !hasRouteDimensionRule(existingRules, routeId)) {
                missing.add(Dimension.ROUTE);
            }
            if (userQps > 0 && !hasScopedRule(existingRules, routeId, SecurityConstants.USER_ID_HEADER)) {
                missing.add(Dimension.USER);
            }
            if (ipQps > 0 && !hasScopedRule(existingRules, routeId, SecurityConstants.CLIENT_IP_HEADER)) {
                missing.add(Dimension.IP);
            }
            if (!missing.isEmpty()) {
                gaps.put(routeId, missing);
            }
        }
        return gaps;
    }

    /** 兜底会填的三个维度。route 总量管总入口，user / IP 按调用方计价，缺一个就是缺一层。 */
    enum Dimension {
        ROUTE, USER, IP
    }

    /**
     * 兜底装了哪些规则必须能在启动日志里看见。IP 维度在 NAT 出口后会把整个出口聚成一个桶
     * （runbook 里写了这个坑），补在一条已评审路由上时运维得知道它存在，否则只会看到莫名的
     * 429。按路由一行，不打 QPS 之外的任何请求数据。
     */
    private void logInstalledRules(Map<String, Set<Dimension>> gaps) {
        log.info("Fallback gateway rate limit filled {} route(s): route-qps={} user-qps={} ip-qps={}",
                gaps.size(), routeQps, userQps, ipQps);
        gaps.forEach((routeId, dimensions) -> log.info(
                "Fallback gateway rate limit route={} dimensions={} owned={}",
                routeId, dimensions, ownedRouteIds.contains(routeId)));
    }

    private List<String> declaredRouteIds() {
        RouteDefinitionLocator locator = routeDefinitionLocatorProvider.getIfAvailable();
        if (locator == null) {
            throw new IllegalStateException("Fallback gateway rate limiting is enabled but no "
                    + "RouteDefinitionLocator is available, so the uncovered routes cannot be determined");
        }
        // 启动线程上阻塞读一次：路由定义来自本地配置，没有 I/O。
        List<RouteDefinition> definitions = locator.getRouteDefinitions()
                .collectList()
                .block(ROUTE_LOOKUP_TIMEOUT);
        if (definitions == null || definitions.isEmpty()) {
            throw new IllegalStateException("Fallback gateway rate limiting is enabled but the route table is "
                    + "empty, so no route would be protected");
        }
        return definitions.stream()
                .map(RouteDefinition::getId)
                .filter(id -> id != null && !id.isBlank())
                .toList();
    }

    /**
     * 覆盖判定必须认 grade：本类补的是 QPS 规则，只有已存在的 <em>QPS</em> 规则才算把这个维度
     * 占住了。
     *
     * <p>{@link SseRateLimitConfig} 给两条流式路由装的是 THREAD grade 的并发上限。那是「同时
     * 在线多少条流」，和「每秒能建多少条」量纲不同，一条也挡不住反复建连又立刻断开。grade 盲的
     * 判定会把它当成 route 维度已覆盖，于是兜底的 QPS 规则被压掉——报表上是 100% 覆盖，实际那
     * 个维度空着。</p>
     */
    private static boolean hasRouteDimensionRule(Set<GatewayFlowRule> rules, String routeId) {
        return rules.stream().anyMatch(rule -> matchesRoute(rule, routeId)
                && rule.getParamItem() == null
                && isQpsRule(rule));
    }

    /**
     * 「这条路由进来时一条规则都没有」——决定 429 记在 fallback: 还是记在路由自己名下。
     *
     * <p>这里刻意<strong>不</strong>认 grade：它问的是归属而不是覆盖。一条路由只要已经有配置类
     * 给它装了规则（哪怕只是 THREAD 的并发上限），那个配置类就已经注册了自己的 block 计数序列，
     * 429 该记在那条序列上，不能被兜底搬到 {@code fallback:} 名下。</p>
     */
    private static boolean hasAnyRule(Set<GatewayFlowRule> rules, String routeId) {
        return rules.stream().anyMatch(rule -> matchesRoute(rule, routeId));
    }

    /** 同 {@link #hasRouteDimensionRule}：按调用方计价的维度也只认 QPS 规则。 */
    private static boolean hasScopedRule(Set<GatewayFlowRule> rules, String routeId, String fieldName) {
        return rules.stream().anyMatch(rule -> matchesRoute(rule, routeId)
                && rule.getParamItem() != null
                && fieldName.equals(rule.getParamItem().getFieldName())
                && isQpsRule(rule));
    }

    private static boolean isQpsRule(GatewayFlowRule rule) {
        return rule.getGrade() == RuleConstant.FLOW_GRADE_QPS;
    }

    private static boolean matchesRoute(GatewayFlowRule rule, String routeId) {
        return routeId.equals(rule.getResource())
                && rule.getResourceMode() == SentinelGatewayConstants.RESOURCE_MODE_ROUTE_ID;
    }

    private GatewayFlowRule baseRule(String routeId, int qps) {
        return new GatewayFlowRule(routeId)
                .setResourceMode(SentinelGatewayConstants.RESOURCE_MODE_ROUTE_ID)
                .setGrade(RuleConstant.FLOW_GRADE_QPS)
                .setCount(qps)
                .setIntervalSec(1);
    }

    private GatewayFlowRule scopedRule(String routeId, int qps, String fieldName) {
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
}
