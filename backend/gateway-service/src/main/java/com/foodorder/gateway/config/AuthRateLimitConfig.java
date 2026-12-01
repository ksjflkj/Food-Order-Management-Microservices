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
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.gateway.route.Route;
import org.springframework.cloud.gateway.support.ServerWebExchangeUtils;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.reactive.function.server.ServerResponse;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * 匿名凭据面（登录、注册、验证码、找回密码）的网关预算。
 *
 * <p>这条路由以前落在 {@code auth-user-service} 通配路由上，而后者不在任何一层限流的
 * 点名范围内，兜底又默认关闭——也就是说全站最值得防刷的入口在网关这层是<em>零</em>规则。
 * 唯一的挡板是 auth-user-service 自己的 Redis 计数，但那层每次判定都要一次 Redis
 * 往返加一次 DB 查询：能拒绝，不能免费拒绝。网关这层的意义是让洪水在进入服务前就变便宜。
 *
 * <p>为什么只有 IP 维度没有 user 维度：这些请求进来时还没有身份，{@code X-User-Id} 要等
 * JWT 鉴权成功才由网关写入。Sentinel 的 {@code ParamFlowChecker} 对 {@code null} 参数值
 * 直接放行，所以在这条路由上配 user 维度是静默空转的。{@code X-Client-IP} 网关对每个请求
 * 都设（含匿名请求），是这里唯一能计价的键。
 *
 * <p>和 {@code ordinary-*} 不同，这里的默认值就是生效值。理由是这条路由的成本画像是已知的、
 * 不需要容量评审才敢下手的：登录要跑 BCrypt（每次几十毫秒 CPU，纯计算，不可摊薄），
 * 验证码要出短信（每条真金白银）。留 0 等于把已经确认存在的漏洞继续留着。
 *
 * <p>两个维度分工不同，缺一不可：IP 维度拦单点爆破，route 总量维度拦「换 IP 的分布式撒网」
 * ——后者每个 IP 都规规矩矩不超速，IP 维度对它恒不触发。
 *
 * <p>这一层和服务侧的时间尺度是错开的：网关按秒钳瞬时峰值，服务侧
 * （{@code AuthRateLimitServiceImpl}）按分钟管长期额度。网关放过的量在服务侧仍然会被
 * 分钟窗口拦住，反过来服务侧管不了的瞬时洪峰由网关吸收。
 */
@Configuration(proxyBeanMethods = false)
public class AuthRateLimitConfig {

    static final String COMMAND_ROUTE_ID = "auth-command";

    /**
     * 单 IP 每秒 5 次。按「人的操作速率」定：一个出口 IP（公司/NAT/校园网）后面同时有人
     * 登录是正常的，5/s 留足余量；而爆破的量级是它的几十倍以上。
     *
     * <p>注意这层的有效性取决于 {@code X-Client-IP} 是真实客户端 IP。网关在代理后面而
     * {@code GATEWAY_AUTH_TRUSTED_PROXY_CIDRS} 没配时，所有请求会共用代理的那一个 IP，
     * 这条规则会退化成全站 5 QPS 的登录上限——那个配置项因此是硬性要求。
     */
    static final int DEFAULT_IP_QPS = 5;

    /**
     * 整条路由每秒 50 次。上限的实际约束是 BCrypt：默认强度 10 每次约几十毫秒 CPU，
     * 50 QPS 已经要占掉好几个核，再高就是拿业务线程给攻击者做哈希。
     *
     * <p>这是单个网关 JVM 的本地预算，不是集群配额；多实例部署时实际总量是它乘以实例数。
     * 需要集群级总量走 {@code cluster-rate-limit.route-qps.auth-command}。
     */
    static final int DEFAULT_ROUTE_QPS = 50;

    private static final String RATE_LIMIT_MESSAGE = "认证请求过于频繁，请稍后重试";
    private static final Set<String> MANAGED_ROUTE_IDS = Set.of(COMMAND_ROUTE_ID);

    private final int routeQps;
    private final int ipQps;
    private final BlockRequestHandler blockRequestHandler;
    private final Map<String, Counter> blockCounters;

    @Autowired
    public AuthRateLimitConfig(
            @Value("${foodorder.gateway.auth-command-qps:" + DEFAULT_ROUTE_QPS + "}") int routeQps,
            @Value("${foodorder.gateway.auth-command-ip-qps:" + DEFAULT_IP_QPS + "}") int ipQps,
            ObjectProvider<MeterRegistry> meterRegistryProvider
    ) {
        this(routeQps, ipQps, meterRegistryProvider.getIfAvailable(SimpleMeterRegistry::new));
    }

    AuthRateLimitConfig(int routeQps, int ipQps) {
        this(routeQps, ipQps, new SimpleMeterRegistry());
    }

    AuthRateLimitConfig(int routeQps, int ipQps, MeterRegistry meterRegistry) {
        validate(routeQps, ipQps);
        this.routeQps = routeQps;
        this.ipQps = ipQps;
        this.blockCounters = GatewayRateLimitMetrics.counters(meterRegistry, MANAGED_ROUTE_IDS);
        BlockRequestHandler previousBlockHandler = GatewayCallbackManager.getBlockHandler();
        this.blockRequestHandler = (exchange, throwable) -> {
            Route route = exchange.getAttribute(ServerWebExchangeUtils.GATEWAY_ROUTE_ATTR);
            if (route == null || !MANAGED_ROUTE_IDS.contains(route.getId())) {
                return previousBlockHandler.handleRequest(exchange, throwable);
            }
            blockCounters.get(route.getId()).increment();
            return ServerResponse.status(HttpStatus.TOO_MANY_REQUESTS)
                    .header(HttpHeaders.RETRY_AFTER, "1")
                    .contentType(MediaType.APPLICATION_JSON)
                    .bodyValue(Result.fail(429, RATE_LIMIT_MESSAGE));
        };
    }

    /**
     * route 维度必须为正：留 0 就是把「凭据面在网关无规则」这个漏洞原样放回去，
     * 而这条路由不存在「等容量评审」的理由（成本画像见类注释）。IP 维度允许显式置 0
     * ——代理网段一时配不出来时，宁可只留总量维度，也不要让所有真实 IP 坍缩成一个后
     * 把全站登录锁死。
     */
    private static void validate(int routeQps, int ipQps) {
        if (routeQps <= 0) {
            throw new IllegalStateException(
                    "Auth gateway route QPS must be greater than 0 for " + COMMAND_ROUTE_ID);
        }
        if (ipQps < 0) {
            throw new IllegalStateException(
                    "Auth gateway per-IP QPS must not be negative for " + COMMAND_ROUTE_ID);
        }
        if (ipQps > routeQps) {
            throw new IllegalStateException(
                    "Auth gateway per-IP QPS must not exceed route QPS for " + COMMAND_ROUTE_ID);
        }
    }

    @PostConstruct
    public void initializeRules() {
        Set<GatewayFlowRule> rules = new HashSet<>(GatewayRuleManager.getRules());
        rules.removeIf(rule -> MANAGED_ROUTE_IDS.contains(rule.getResource())
                && rule.getResourceMode() == SentinelGatewayConstants.RESOURCE_MODE_ROUTE_ID);

        rules.add(routeRule());
        if (ipQps > 0) {
            rules.add(ipRule());
        }

        GatewayRuleManager.loadRules(rules);
        GatewayCallbackManager.setBlockHandler(blockRequestHandler);
    }

    private GatewayFlowRule routeRule() {
        return new GatewayFlowRule(COMMAND_ROUTE_ID)
                .setResourceMode(SentinelGatewayConstants.RESOURCE_MODE_ROUTE_ID)
                .setGrade(RuleConstant.FLOW_GRADE_QPS)
                .setCount(routeQps)
                .setIntervalSec(1);
    }

    private GatewayFlowRule ipRule() {
        return new GatewayFlowRule(COMMAND_ROUTE_ID)
                .setResourceMode(SentinelGatewayConstants.RESOURCE_MODE_ROUTE_ID)
                .setGrade(RuleConstant.FLOW_GRADE_QPS)
                .setCount(ipQps)
                .setIntervalSec(1)
                .setParamItem(new GatewayParamFlowItem()
                        .setParseStrategy(SentinelGatewayConstants.PARAM_PARSE_STRATEGY_HEADER)
                        .setFieldName(SecurityConstants.CLIENT_IP_HEADER)
                        .setMatchStrategy(SentinelGatewayConstants.PARAM_MATCH_STRATEGY_EXACT));
    }
}
