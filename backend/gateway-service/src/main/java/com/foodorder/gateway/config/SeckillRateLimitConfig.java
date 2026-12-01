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
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.gateway.route.Route;
import org.springframework.cloud.gateway.support.ServerWebExchangeUtils;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.reactive.function.server.ServerResponse;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Installs local Sentinel gateway budgets for the five public seckill surfaces.
 *
 * <p>Separate route resources prevent polling, browsing and management traffic
 * from consuming the purchase budget. These rules are still local to one
 * gateway JVM; cluster-wide budgeting is a separate Phase 2 concern.</p>
 */
@Configuration
public class SeckillRateLimitConfig {

    static final String PURCHASE_ROUTE_ID = "seckill-purchase";
    static final String RESULT_ROUTE_ID = "seckill-result";
    static final String BROWSE_ROUTE_ID = "seckill-browse";
    static final String MERCHANT_ROUTE_ID = "seckill-merchant";
    static final String ADMIN_ROUTE_ID = "seckill-admin";
    private static final String LEGACY_ROUTE_ID = "seckill-service";
    private static final Set<String> MANAGED_ROUTE_IDS = Set.of(
            PURCHASE_ROUTE_ID, RESULT_ROUTE_ID, BROWSE_ROUTE_ID, MERCHANT_ROUTE_ID, ADMIN_ROUTE_ID);
    private static final Set<String> RULE_RESOURCE_IDS = Set.of(
            PURCHASE_ROUTE_ID, RESULT_ROUTE_ID, BROWSE_ROUTE_ID, MERCHANT_ROUTE_ID, ADMIN_ROUTE_ID,
            LEGACY_ROUTE_ID);
    private static final String RATE_LIMIT_MESSAGE = "抢购火爆，请稍后重试";

    private final List<ResourceBudget> budgets;
    private final BlockRequestHandler blockRequestHandler;
    private final Map<String, Counter> blockCounters;

    @Autowired
    public SeckillRateLimitConfig(
            @Value("${foodorder.gateway.seckill-purchase-qps:300}") int purchaseQps,
            @Value("${foodorder.gateway.seckill-purchase-user-qps:2}") int purchaseUserQps,
            @Value("${foodorder.gateway.seckill-result-qps:300}") int resultQps,
            @Value("${foodorder.gateway.seckill-result-user-qps:2}") int resultUserQps,
            @Value("${foodorder.gateway.seckill-browse-qps:300}") int browseQps,
            @Value("${foodorder.gateway.seckill-browse-ip-qps:2}") int browseIpQps,
            @Value("${foodorder.gateway.seckill-merchant-qps:300}") int merchantQps,
            @Value("${foodorder.gateway.seckill-merchant-user-qps:2}") int merchantUserQps,
            @Value("${foodorder.gateway.seckill-admin-qps:300}") int adminQps,
            @Value("${foodorder.gateway.seckill-admin-user-qps:2}") int adminUserQps,
            ObjectProvider<MeterRegistry> meterRegistryProvider
    ) {
        this(configuredBudgets(
                purchaseQps, purchaseUserQps,
                resultQps, resultUserQps,
                browseQps, browseIpQps,
                merchantQps, merchantUserQps,
                adminQps, adminUserQps
        ), meterRegistryProvider.getIfAvailable(SimpleMeterRegistry::new));
    }

    SeckillRateLimitConfig(
            int purchaseQps,
            int purchaseUserQps,
            int resultQps,
            int resultUserQps,
            int browseQps,
            int browseIpQps,
            int merchantQps,
            int merchantUserQps,
            int adminQps,
            int adminUserQps
    ) {
        this(configuredBudgets(
                purchaseQps, purchaseUserQps,
                resultQps, resultUserQps,
                browseQps, browseIpQps,
                merchantQps, merchantUserQps,
                adminQps, adminUserQps
        ), new SimpleMeterRegistry());
    }

    private static List<ResourceBudget> configuredBudgets(
            int purchaseQps,
            int purchaseUserQps,
            int resultQps,
            int resultUserQps,
            int browseQps,
            int browseIpQps,
            int merchantQps,
            int merchantUserQps,
            int adminQps,
            int adminUserQps
    ) {
        return List.of(
                budget(PURCHASE_ROUTE_ID, purchaseQps, purchaseUserQps,
                        SecurityConstants.USER_ID_HEADER),
                budget(RESULT_ROUTE_ID, resultQps, resultUserQps,
                        SecurityConstants.USER_ID_HEADER),
                budget(BROWSE_ROUTE_ID, browseQps, browseIpQps,
                        SecurityConstants.CLIENT_IP_HEADER),
                budget(MERCHANT_ROUTE_ID, merchantQps, merchantUserQps,
                        SecurityConstants.USER_ID_HEADER),
                budget(ADMIN_ROUTE_ID, adminQps, adminUserQps,
                        SecurityConstants.USER_ID_HEADER)
        );
    }

    /** Applies the former shared budget to every new resource for test compatibility. */
    public SeckillRateLimitConfig(int qps, int userQps) {
        this(legacyBudgets(qps, userQps), new SimpleMeterRegistry());
    }

    SeckillRateLimitConfig(int qps, int userQps, MeterRegistry meterRegistry) {
        this(legacyBudgets(qps, userQps), meterRegistry);
    }

    private SeckillRateLimitConfig(List<ResourceBudget> budgets) {
        this(budgets, new SimpleMeterRegistry());
    }

    SeckillRateLimitConfig(List<ResourceBudget> budgets, MeterRegistry meterRegistry) {
        this.budgets = List.copyOf(budgets);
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

    private static ResourceBudget budget(String routeId, int qps, int scopedQps, String fieldName) {
        if (qps <= 0) {
            throw new IllegalArgumentException("Seckill gateway QPS must be greater than 0 for " + routeId);
        }
        if (scopedQps < 0) {
            throw new IllegalArgumentException("Seckill scoped QPS must not be negative for " + routeId);
        }
        return new ResourceBudget(routeId, qps, scopedQps, fieldName);
    }

    private static List<ResourceBudget> legacyBudgets(int qps, int userQps) {
        if (qps <= 0) {
            throw new IllegalArgumentException("Seckill gateway QPS must be greater than 0");
        }
        if (userQps < 0) {
            throw new IllegalArgumentException("Seckill per-user QPS must not be negative");
        }
        return List.of(
                new ResourceBudget(PURCHASE_ROUTE_ID, qps, userQps, SecurityConstants.USER_ID_HEADER),
                new ResourceBudget(RESULT_ROUTE_ID, qps, userQps, SecurityConstants.USER_ID_HEADER),
                new ResourceBudget(BROWSE_ROUTE_ID, qps, userQps, SecurityConstants.CLIENT_IP_HEADER),
                new ResourceBudget(MERCHANT_ROUTE_ID, qps, userQps, SecurityConstants.USER_ID_HEADER),
                new ResourceBudget(ADMIN_ROUTE_ID, qps, userQps, SecurityConstants.USER_ID_HEADER)
        );
    }

    @PostConstruct
    public void initializeRules() {
        Set<GatewayFlowRule> rules = new HashSet<>(GatewayRuleManager.getRules());
        rules.removeIf(rule -> RULE_RESOURCE_IDS.contains(rule.getResource())
                && rule.getResourceMode() == SentinelGatewayConstants.RESOURCE_MODE_ROUTE_ID);

        for (ResourceBudget budget : budgets) {
            rules.add(routeRule(budget));
            if (budget.scopedQps() > 0) {
                rules.add(scopedRule(budget));
            }
        }

        GatewayRuleManager.loadRules(rules);
        GatewayCallbackManager.setBlockHandler(blockRequestHandler);
    }

    private GatewayFlowRule routeRule(ResourceBudget budget) {
        return new GatewayFlowRule(budget.routeId())
                .setResourceMode(SentinelGatewayConstants.RESOURCE_MODE_ROUTE_ID)
                .setGrade(RuleConstant.FLOW_GRADE_QPS)
                .setCount(budget.qps())
                .setIntervalSec(1);
    }

    private GatewayFlowRule scopedRule(ResourceBudget budget) {
        return new GatewayFlowRule(budget.routeId())
                .setResourceMode(SentinelGatewayConstants.RESOURCE_MODE_ROUTE_ID)
                .setGrade(RuleConstant.FLOW_GRADE_QPS)
                .setCount(budget.scopedQps())
                .setIntervalSec(1)
                .setParamItem(new GatewayParamFlowItem()
                        .setParseStrategy(SentinelGatewayConstants.PARAM_PARSE_STRATEGY_HEADER)
                        .setFieldName(budget.fieldName())
                        .setMatchStrategy(SentinelGatewayConstants.PARAM_MATCH_STRATEGY_EXACT));
    }

    private record ResourceBudget(String routeId, int qps, int scopedQps, String fieldName) {
    }
}
