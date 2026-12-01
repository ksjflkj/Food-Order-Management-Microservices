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
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Optional local Sentinel budgets for high-cost ordinary gateway commands.
 *
 * <p>Every budget defaults to {@code 0}, which means that the corresponding
 * rule is not installed until a capacity review supplies a value. A non-zero
 * value is a per-route, per-gateway-JVM budget; it is not a cluster-wide
 * quota. Shared/distributed enforcement is a separate deployment concern.</p>
 *
 * <p>With {@code ordinary-budget-required=true} both the route QPS and the
 * per-user QPS must be positive for all six routes. The IP dimension stays
 * optional because only file upload wires it.</p>
 */
@Configuration(proxyBeanMethods = false)
public class OrdinaryRateLimitConfig {

    static final String ORDER_CREATE_ROUTE_ID = "order-create";
    static final String PAYMENT_COMMAND_ROUTE_ID = "payment-command";
    static final String WALLET_RECHARGE_ROUTE_ID = "wallet-recharge";
    static final String FILE_UPLOAD_ROUTE_ID = "file-upload";
    static final String AI_COMMAND_ROUTE_ID = "ai-command";
    static final String NOTIFICATION_COMMAND_ROUTE_ID = "notification-command";

    private static final String RATE_LIMIT_MESSAGE = "请求过于频繁，请稍后重试";
    private static final Set<String> MANAGED_ROUTE_IDS = Set.of(
            ORDER_CREATE_ROUTE_ID,
            PAYMENT_COMMAND_ROUTE_ID,
            WALLET_RECHARGE_ROUTE_ID,
            FILE_UPLOAD_ROUTE_ID,
            AI_COMMAND_ROUTE_ID,
            NOTIFICATION_COMMAND_ROUTE_ID
    );
    private static final Set<String> RULE_RESOURCE_IDS = MANAGED_ROUTE_IDS;

    private final List<ResourceBudget> budgets;
    private final BlockRequestHandler blockRequestHandler;
    private final Map<String, Counter> blockCounters;
    private final boolean requireConfiguredBudgets;

    @Autowired
    public OrdinaryRateLimitConfig(
            @Value("${foodorder.gateway.ordinary-order-create-qps:0}") int orderCreateQps,
            @Value("${foodorder.gateway.ordinary-order-create-user-qps:0}") int orderCreateUserQps,
            @Value("${foodorder.gateway.ordinary-payment-command-qps:0}") int paymentCommandQps,
            @Value("${foodorder.gateway.ordinary-payment-command-user-qps:0}") int paymentCommandUserQps,
            @Value("${foodorder.gateway.ordinary-wallet-recharge-qps:0}") int walletRechargeQps,
            @Value("${foodorder.gateway.ordinary-wallet-recharge-user-qps:0}") int walletRechargeUserQps,
            @Value("${foodorder.gateway.ordinary-file-upload-qps:0}") int fileUploadQps,
            @Value("${foodorder.gateway.ordinary-file-upload-user-qps:0}") int fileUploadUserQps,
            @Value("${foodorder.gateway.ordinary-file-upload-ip-qps:0}") int fileUploadIpQps,
            @Value("${foodorder.gateway.ordinary-ai-command-qps:0}") int aiCommandQps,
            @Value("${foodorder.gateway.ordinary-ai-command-user-qps:0}") int aiCommandUserQps,
            @Value("${foodorder.gateway.ordinary-notification-command-qps:0}") int notificationCommandQps,
            @Value("${foodorder.gateway.ordinary-notification-command-user-qps:0}") int notificationCommandUserQps,
            @Value("${foodorder.gateway.ordinary-budget-required:false}") boolean requireConfiguredBudgets,
            ObjectProvider<MeterRegistry> meterRegistryProvider
    ) {
        this(configuredBudgets(
                orderCreateQps, orderCreateUserQps,
                paymentCommandQps, paymentCommandUserQps,
                walletRechargeQps, walletRechargeUserQps,
                fileUploadQps, fileUploadUserQps, fileUploadIpQps,
                aiCommandQps, aiCommandUserQps,
                notificationCommandQps, notificationCommandUserQps
        ), meterRegistryProvider.getIfAvailable(SimpleMeterRegistry::new), requireConfiguredBudgets);
    }

    OrdinaryRateLimitConfig(
            int orderCreateQps,
            int orderCreateUserQps,
            int paymentCommandQps,
            int paymentCommandUserQps,
            int walletRechargeQps,
            int walletRechargeUserQps,
            int fileUploadQps,
            int fileUploadUserQps,
            int fileUploadIpQps,
            int aiCommandQps,
            int aiCommandUserQps,
            int notificationCommandQps,
            int notificationCommandUserQps
    ) {
        this(configuredBudgets(
                orderCreateQps, orderCreateUserQps,
                paymentCommandQps, paymentCommandUserQps,
                walletRechargeQps, walletRechargeUserQps,
                fileUploadQps, fileUploadUserQps, fileUploadIpQps,
                aiCommandQps, aiCommandUserQps,
                notificationCommandQps, notificationCommandUserQps
        ), new SimpleMeterRegistry(), false);
    }

    private static List<ResourceBudget> configuredBudgets(
            int orderCreateQps,
            int orderCreateUserQps,
            int paymentCommandQps,
            int paymentCommandUserQps,
            int walletRechargeQps,
            int walletRechargeUserQps,
            int fileUploadQps,
            int fileUploadUserQps,
            int fileUploadIpQps,
            int aiCommandQps,
            int aiCommandUserQps,
            int notificationCommandQps,
            int notificationCommandUserQps
    ) {
        return List.of(
                budget(ORDER_CREATE_ROUTE_ID, orderCreateQps, orderCreateUserQps, 0),
                budget(PAYMENT_COMMAND_ROUTE_ID, paymentCommandQps, paymentCommandUserQps, 0),
                budget(WALLET_RECHARGE_ROUTE_ID, walletRechargeQps, walletRechargeUserQps, 0),
                budget(FILE_UPLOAD_ROUTE_ID, fileUploadQps, fileUploadUserQps, fileUploadIpQps),
                budget(AI_COMMAND_ROUTE_ID, aiCommandQps, aiCommandUserQps, 0),
                budget(NOTIFICATION_COMMAND_ROUTE_ID,
                        notificationCommandQps, notificationCommandUserQps, 0)
        );
    }

    OrdinaryRateLimitConfig(List<ResourceBudget> budgets) {
        this(budgets, new SimpleMeterRegistry(), false);
    }

    OrdinaryRateLimitConfig(List<ResourceBudget> budgets, boolean requireConfiguredBudgets) {
        this(budgets, new SimpleMeterRegistry(), requireConfiguredBudgets);
    }

    OrdinaryRateLimitConfig(List<ResourceBudget> budgets, MeterRegistry meterRegistry) {
        this(budgets, meterRegistry, false);
    }

    OrdinaryRateLimitConfig(
            List<ResourceBudget> budgets,
            MeterRegistry meterRegistry,
            boolean requireConfiguredBudgets
    ) {
        this.budgets = List.copyOf(budgets);
        this.requireConfiguredBudgets = requireConfiguredBudgets;
        validateConfiguredBudgets();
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

    static ResourceBudget budget(String routeId, int routeQps, int userQps, int ipQps) {
        if (!MANAGED_ROUTE_IDS.contains(routeId)) {
            throw new IllegalArgumentException("Unknown ordinary gateway route: " + routeId);
        }
        if (routeQps < 0 || userQps < 0 || ipQps < 0) {
            throw new IllegalArgumentException("Ordinary gateway QPS values must not be negative for " + routeId);
        }
        return new ResourceBudget(routeId, routeQps, userQps, ipQps);
    }

    private void validateConfiguredBudgets() {
        if (!requireConfiguredBudgets) {
            return;
        }
        Map<String, ResourceBudget> budgetsByRoute = budgets.stream()
                .collect(Collectors.toMap(ResourceBudget::routeId, Function.identity(),
                        (left, right) -> left));
        for (String routeId : MANAGED_ROUTE_IDS) {
            ResourceBudget budget = budgetsByRoute.get(routeId);
            if (budget == null || budget.routeQps() <= 0) {
                throw new IllegalStateException(
                        "Ordinary gateway budget is required and route QPS must be greater than 0 for "
                                + routeId);
            }
            // 只钉 route 维度是不够的：user QPS 留 0 时该维度规则根本不装载，单个用户可以把
            // 整条 route 预算吃干。门禁的意义就是「评审过了」，评审过的预算不可能漏掉用户维度。
            // IP 维度仍然可选——只有文件上传接了这个维度，其余五条路由恒为 0。
            if (budget.userQps() <= 0) {
                throw new IllegalStateException(
                        "Ordinary gateway budget is required and user QPS must be greater than 0 for "
                                + routeId);
            }
            if (budget.ipQps() < 0) {
                throw new IllegalStateException(
                        "Ordinary gateway scoped QPS must not be negative for " + routeId);
            }
            if (budget.userQps() > budget.routeQps() || budget.ipQps() > budget.routeQps()) {
                throw new IllegalStateException(
                        "Ordinary gateway scoped QPS must not exceed route QPS for " + routeId);
            }
        }
    }

    @PostConstruct
    public void initializeRules() {
        Set<GatewayFlowRule> rules = new HashSet<>(GatewayRuleManager.getRules());
        rules.removeIf(rule -> RULE_RESOURCE_IDS.contains(rule.getResource())
                && rule.getResourceMode() == SentinelGatewayConstants.RESOURCE_MODE_ROUTE_ID);

        for (ResourceBudget budget : budgets) {
            if (budget.routeQps() > 0) {
                rules.add(routeRule(budget.routeId(), budget.routeQps()));
            }
            if (budget.userQps() > 0) {
                rules.add(scopedRule(budget.routeId(), budget.userQps(), SecurityConstants.USER_ID_HEADER));
            }
            if (budget.ipQps() > 0) {
                rules.add(scopedRule(budget.routeId(), budget.ipQps(), SecurityConstants.CLIENT_IP_HEADER));
            }
        }

        GatewayRuleManager.loadRules(rules);
        GatewayCallbackManager.setBlockHandler(blockRequestHandler);
    }

    private GatewayFlowRule routeRule(String routeId, int qps) {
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

    record ResourceBudget(String routeId, int routeQps, int userQps, int ipQps) {
    }
}
