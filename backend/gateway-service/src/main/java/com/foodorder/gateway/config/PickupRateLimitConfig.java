package com.foodorder.gateway.config;

import com.alibaba.csp.sentinel.adapter.gateway.common.SentinelGatewayConstants;
import com.alibaba.csp.sentinel.adapter.gateway.common.rule.GatewayFlowRule;
import com.alibaba.csp.sentinel.adapter.gateway.common.rule.GatewayParamFlowItem;
import com.alibaba.csp.sentinel.adapter.gateway.common.rule.GatewayRuleManager;
import com.alibaba.csp.sentinel.slots.block.RuleConstant;
import com.foodorder.common.constant.SecurityConstants;
import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import java.util.HashSet;

/** 网关按认证用户钳制瞬时流量；跨实例猜码预算由订单数据库的锁定计数统一执行。 */
@Configuration(proxyBeanMethods=false)
public class PickupRateLimitConfig {
    static final String ROUTE = "order-pickup";
    private final int routeQps;
    private final int userQps;
    public PickupRateLimitConfig(@Value("${foodorder.pickup-rate-limit.route-qps:100}") int routeQps,
            @Value("${foodorder.pickup-rate-limit.user-qps:2}") int userQps) {
        if (routeQps <= 0 || userQps <= 0) { throw new IllegalArgumentException("Pickup gateway budgets must be positive"); }
        this.routeQps=routeQps; this.userQps=userQps;
    }
    @PostConstruct public void install() {
        var rules = new HashSet<>(GatewayRuleManager.getRules()); rules.removeIf(rule->ROUTE.equals(rule.getResource()));
        rules.add(new GatewayFlowRule(ROUTE).setGrade(RuleConstant.FLOW_GRADE_QPS).setCount(routeQps).setIntervalSec(1));
        rules.add(new GatewayFlowRule(ROUTE).setGrade(RuleConstant.FLOW_GRADE_QPS).setCount(userQps).setIntervalSec(1)
                .setParamItem(new GatewayParamFlowItem().setParseStrategy(SentinelGatewayConstants.PARAM_PARSE_STRATEGY_HEADER)
                        .setFieldName(SecurityConstants.USER_ID_HEADER)));
        GatewayRuleManager.loadRules(rules);
    }
}
