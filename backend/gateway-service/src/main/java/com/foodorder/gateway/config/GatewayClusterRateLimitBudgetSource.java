package com.foodorder.gateway.config;

import com.foodorder.gateway.metrics.GatewayClusterRateLimitRefreshMetrics;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.cloud.context.environment.EnvironmentChangeEvent;
import org.springframework.context.ApplicationListener;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import java.util.concurrent.atomic.AtomicReference;

/**
 * 集群限流预算的唯一运行态来源：持有一份校验过的不可变快照，并在 {@code /actuator/refresh}
 * 之后**校验通过才替换**它。
 *
 * <p>为什么集群预算可以热调、而本机 Sentinel 规则不行——这是全仓唯一一处「限流阈值可以不重启
 * 改」的地方，理由必须留在代码里：
 *
 * <ul>
 *   <li>集群限流的每一项都是**每请求现读**的（window、三个维度的额度、keyPrefix、redisTimeout），
 *       没有任何东西在启动期被烘进规则对象。换一份快照就是下一个请求换一套额度，没有别的状态
 *       需要跟着迁移。</li>
 *   <li>本机 Sentinel 规则不是这样：{@code GatewayRuleManager.loadRules} / {@code ParamFlowRuleManager
 *       .loadRules} 都是**全量替换**，而网关有六个配置类各自在 {@code @PostConstruct} 里对同一个
 *       共享规则集做「读—改—写」。任何一处推一份完整规则进去，都会静默抹掉另外五处的规则。</li>
 *   <li>更硬的一条：{@code ParamFlowRuleManager} 重载参数规则时会
 *       {@code ParameterMetric.clearForRule(rule)}，而它删的是 {@code threadCountMap.remove(paramIdx)}
 *       ——SSE 那条 THREAD grade 规则的**实时并发计数**整个被清零。此时已开着的 N 条流不再被计数，
 *       网关会在 N 条之上再放进一整份上限（256+32），而下游连接池是按 288 定死的 {@code fixed}。
 *       雪上加霜的是 paramIdx 由 {@code HashSet} 迭代顺序决定，把 {@code sse-*-user-qps} 从 0 调成
 *       正数就会让 THREAD 规则换一个 idx，也就是恰好触发这个清零。</li>
 * </ul>
 *
 * 也就是说，出事时最自然的操作（调紧 SSE 上限、推下去、reload）恰好会弄坏网关唯一守着连接池的
 * 那个计数器。所以本机规则明确是「改完重启」，只有集群预算走刷新。
 *
 * <p>刷新不用 {@code ConfigurationPropertiesRebinder}，而是自己从 {@code Environment} 重新绑定：
 * rebinder 是对活着的实例逐个调 setter，再 {@code initializeBean} 触发校验，校验失败时 setter
 * 已经全落地——留下 {@code enabled=true} 配着 0 额度这种半更新状态，正好是限流器判 FAULTED、
 * 写入口全部 503 的形状。而且 rebinder 会把异常抛回 {@code ContextRefresher.refresh()}，一个
 * 配错会让整轮刷新中断，后面的 bean 全都不刷。这里先绑定出一个新实例、校验通过才换引用，
 * 配错就只是没换上，旧预算继续生效。
 */
@Slf4j
@Component
public class GatewayClusterRateLimitBudgetSource implements ApplicationListener<EnvironmentChangeEvent> {
    private static final String PREFIX = "foodorder.gateway.cluster-rate-limit";

    private final Environment environment;
    private final GatewayClusterRateLimitRefreshMetrics metrics;
    private final AtomicReference<GatewayClusterRateLimitBudget> current;

    /**
     * 初始快照直接取启动期已绑定并校验过的 properties bean，不在这里重绑一次：启动期的绑定
     * 错误（类型转不过去、未知 key）由 Spring 自己报，报得比这里清楚。
     */
    public GatewayClusterRateLimitBudgetSource(
            GatewayClusterRateLimitProperties properties,
            Environment environment,
            GatewayClusterRateLimitRefreshMetrics metrics
    ) {
        this.environment = environment;
        this.metrics = metrics;
        this.current = new AtomicReference<>(GatewayClusterRateLimitBudget.validated(properties));
    }

    /** 每个请求只调一次，拿到的快照在这次请求内自洽。 */
    public GatewayClusterRateLimitBudget budget() {
        return current.get();
    }

    /**
     * 不按事件里的 key 名过滤。{@code EnvironmentChangeEvent} 带的是**property source 里的原始
     * key**——`.env.gateway` 里是 {@code GATEWAY_CLUSTER_ORDER_CREATE_QPS}，application.yml 里是
     * 带 {@code ${...}} 占位符的那一行，两者都和 {@code foodorder.gateway.cluster-rate-limit.*}
     * 对不上。按前缀过滤会漏掉全部真实改动。所以每次事件都重新绑定一遍，再靠快照逐字段比对
     * 判断「这次是不是真换了预算」。绑定一份配置对象的开销远小于一次刷新本身。
     */
    @Override
    public void onApplicationEvent(EnvironmentChangeEvent event) {
        GatewayClusterRateLimitBudget candidate;
        try {
            candidate = GatewayClusterRateLimitBudget.validated(bind());
        } catch (RuntimeException ex) {
            // 不往外抛：抛出去会让整轮 refresh 中断，后面的 bean 一个都不刷，一个配错的影响
            // 面比它本身大得多。留下旧预算 + ERROR + 计数，告警按计数走。
            metrics.rejected();
            log.error("集群限流预算刷新被拒绝，继续使用上一份预算：{}；当前生效 {}",
                    ex.getMessage(), current.get());
            return;
        }
        GatewayClusterRateLimitBudget previous = current.getAndSet(candidate);
        if (candidate.equals(previous)) {
            // 刷新大多是为了别的配置，预算没动时不打日志也不计数：否则「预算变过」这个信号
            // 会被每次无关刷新冲淡，告警和排查都没法用它。
            log.debug("集群限流预算刷新后无变化：{}", candidate);
            return;
        }
        metrics.applied();
        log.info("集群限流预算已刷新：{} -> {}", previous, candidate);
    }

    private GatewayClusterRateLimitProperties bind() {
        return Binder.get(environment)
                .bind(PREFIX, Bindable.of(GatewayClusterRateLimitProperties.class))
                // 整个前缀都没配时用出厂默认值，语义和启动期一致（默认 enabled=false）。
                .orElseGet(GatewayClusterRateLimitProperties::new);
    }
}
