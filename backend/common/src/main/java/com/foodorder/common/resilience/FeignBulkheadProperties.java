package com.foodorder.common.resilience;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 每个 Feign 熔断资源的并发隔离舱（bulkhead）预算。
 *
 * <p>为什么熔断器不够：本仓的 Feign 调用是同步的，熔断只在「失败率/慢调用比例攒够样本」之后才开。
 * 在攒样本的这段时间里，下游每慢一点，调用线程就多占一点——一个 3s 读超时的下游能让 64 个容器线程
 * 全部堵在它身上，此时本服务其它与该下游无关的接口一起不可用。这是典型的「一个依赖拖垮整个服务」，
 * 熔断器打开得再及时也救不回已经被占满的线程。隔离舱把每个下游能占用的线程数封顶，让故障止步于
 * 该依赖自己的额度。
 *
 * <p>实现方式是给每个熔断资源额外装一条 {@code FLOW_GRADE_THREAD} 的 Sentinel 流控规则，
 * 复用熔断器已经在用的那个 {@code SphU.entry}，所以**不引入任何新线程池**——被拒的请求走的是
 * 和熔断一样的 fallback 路径（{@code SentinelCircuitBreaker} 捕获 {@code BlockException} 后
 * 直接 {@code fallback.apply}，不会 {@code Tracer.trace}，因此隔离舱的拒绝不会污染熔断统计）。
 */
@ConfigurationProperties(prefix = "foodorder.feign.bulkhead")
public class FeignBulkheadProperties {
    /** 默认额度。取容器线程上限（64）的一半：单个下游最多占走一半线程，另一半留给其它依赖和纯本地请求。 */
    static final int DEFAULT_MAX_CONCURRENT_CALLS = 32;

    private boolean enabled = true;
    private int maxConcurrentCalls = DEFAULT_MAX_CONCURRENT_CALLS;

    /**
     * 按资源名覆盖默认额度。键是熔断资源名，也就是 Spring Cloud OpenFeign 解析出的名字：
     * **声明了 contextId 就是 contextId**，否则是 {@code @FeignClient(name)}；方法级资源形如
     * {@code wallet-service#findTransaction(String)}，yml 里要用 {@code "[...]"} 包起来。
     *
     * <p>写错键不会报错，只是这条覆盖永远不生效（静默退回默认额度）——
     * {@code FeignBulkheadOverrideContractTest} 会扫全仓 @FeignClient 把键钉住
     * （测试类不在 main 的编译类路径上，所以这里只能用 {@code @code} 不能用 {@code @link}）。
     */
    private final Map<String, Integer> overrides = new LinkedHashMap<>();

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public int getMaxConcurrentCalls() {
        return maxConcurrentCalls;
    }

    public void setMaxConcurrentCalls(int maxConcurrentCalls) {
        this.maxConcurrentCalls = maxConcurrentCalls;
    }

    public Map<String, Integer> getOverrides() {
        return overrides;
    }

    /**
     * 某个资源实际生效的额度。覆盖值非正时退回默认额度而不是关掉隔离舱：
     * 「配 0 就等于没限制」是最容易误用的语义，真要关整个隔离舱用 {@code enabled=false}。
     */
    int resolveMaxConcurrentCalls(String resource) {
        Integer override = overrides.get(resource);
        if (override != null && override > 0) {
            return override;
        }
        return maxConcurrentCalls;
    }
}
