package com.foodorder.common.resilience;

import com.alibaba.cloud.circuitbreaker.sentinel.SentinelCircuitBreakerFactory;
import com.alibaba.cloud.circuitbreaker.sentinel.SentinelConfigBuilder;
import com.alibaba.csp.sentinel.slots.block.RuleConstant;
import com.alibaba.csp.sentinel.slots.block.degrade.DegradeRule;
import com.alibaba.csp.sentinel.slots.block.flow.FlowException;
import com.alibaba.csp.sentinel.slots.block.flow.FlowRule;
import com.alibaba.csp.sentinel.slots.block.flow.FlowRuleManager;
import com.foodorder.common.exception.BusinessException;
import feign.FeignException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cloud.client.circuitbreaker.CircuitBreaker;
import org.springframework.cloud.client.circuitbreaker.NoFallbackAvailableException;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Function;
import java.util.function.Supplier;

final class FoodOrderSentinelCircuitBreakerFactory extends SentinelCircuitBreakerFactory {
    private static final Logger log = LoggerFactory.getLogger(FoodOrderSentinelCircuitBreakerFactory.class);
    private static final String DOWNSTREAM_UNAVAILABLE_MESSAGE = "下游服务暂时不可用，请稍后重试";

    private final FeignBulkheadProperties bulkheadProperties;
    /** 已装过隔离舱规则的资源。{@code create(id)} 每次调用都会进来，装载只做一次。 */
    private final Set<String> bulkheadInstalledResources = ConcurrentHashMap.newKeySet();
    private final Map<String, ReentrantLock> bulkheadAdmissionLocks = new ConcurrentHashMap<>();

    FoodOrderSentinelCircuitBreakerFactory(FeignBulkheadProperties bulkheadProperties) {
        this.bulkheadProperties = bulkheadProperties;
    }

    /**
     * 让每个资源持有自己的 default 规则实例。
     *
     * <p>为什么需要这一层：Spring Cloud Alibaba 的 {@code CircuitBreakerRuleChangeListener#configureDefault}
     * 把 default 规则的 {@code List<DegradeRule>} 在 lambda 之外捕获，于是所有没有显式规则键的资源
     * （本仓约 40 个 Feign 客户端）共用同一批 {@code DegradeRule} 对象。而
     * {@code SentinelCircuitBreaker} 构造时会对这些对象做 {@code rule.setResource(自己的资源名)}
     * 再把「现有规则 ∪ 自己的规则」整体 loadRules。由于 {@code DegradeRuleManager} 只在
     * {@code rule.equals(cb.getRule())} 时复用已有熔断器（equals 含 resource），规则对象被下一个
     * 客户端改写 resource 后，上一个资源既没有规则、也丢掉了已累积的失败统计——多个 default
     * 客户端交替被调用时，熔断阈值实际上永远攒不满。
     *
     * <p>{@code create(id)} 走的是 {@code computeIfAbsent(id, defaultConfiguration)}，所以这里包一层
     * 复制，每个资源 id 只会复制一次并被缓存下来，之后的 {@code setResource} 只动自己的对象，
     * 合并 loadRules 就变成各资源规则的累加而不是互相搬走。显式配了规则键的资源（yml 里
     * {@code feign.sentinel.rules} 的每个 key 各有独立 List）本来就不共享对象，无需处理。
     */
    @Override
    public void configureDefault(
            Function<String, SentinelConfigBuilder.SentinelCircuitBreakerConfiguration> defaultConfiguration) {
        super.configureDefault(id -> {
            SentinelConfigBuilder.SentinelCircuitBreakerConfiguration shared = defaultConfiguration.apply(id);
            return new SentinelConfigBuilder(id)
                    .entryType(shared.getEntryType())
                    .rules(copyRules(shared.getRules()))
                    .build();
        });
    }

    private static List<DegradeRule> copyRules(List<DegradeRule> rules) {
        if (rules == null) {
            return new ArrayList<>();
        }
        List<DegradeRule> copies = new ArrayList<>(rules.size());
        for (DegradeRule rule : rules) {
            copies.add(copyRule(rule));
        }
        return copies;
    }

    /**
     * 逐字段复制。漏抄一个字段不会报错，只会静默走偏，两种都很难查：timeWindow 默认 0 会让
     * {@code DegradeRuleManager#isValidRule} 判定整条规则非法，只打一行 warn 就丢掉（等于关掉熔断）；
     * 而 minRequestAmount（默认 5）、statIntervalMs（默认 1000）各有非零默认值，漏抄则规则依然「合法」，
     * 只是阈值悄悄变成了库的默认值。{@code FoodOrderSentinelCircuitBreakerFactoryTest} 用反射比对
     * 全部声明字段把这点钉住——库升级新增字段时也会先红。
     */
    static DegradeRule copyRule(DegradeRule rule) {
        DegradeRule copy = new DegradeRule();
        copy.setGrade(rule.getGrade());
        copy.setCount(rule.getCount());
        copy.setTimeWindow(rule.getTimeWindow());
        copy.setMinRequestAmount(rule.getMinRequestAmount());
        copy.setSlowRatioThreshold(rule.getSlowRatioThreshold());
        copy.setStatIntervalMs(rule.getStatIntervalMs());
        copy.setId(rule.getId());
        copy.setResource(rule.getResource());
        copy.setLimitApp(rule.getLimitApp());
        copy.setRegex(rule.isRegex());
        return copy;
    }

    @Override
    public CircuitBreaker create(String id) {
        installBulkheadRule(id);
        ReentrantLock admissionLock = bulkheadProperties.isEnabled()
                ? bulkheadAdmissionLocks.computeIfAbsent(id, ignored -> new ReentrantLock()) : null;
        return new BusinessAwareCircuitBreaker(id, super.create(id), admissionLock);
    }

    /**
     * 给资源装一条并发数流控规则，作为该下游的隔离舱。
     *
     * <p>为什么装在熔断器用的同一个资源上：{@code SentinelCircuitBreaker#run} 里
     * {@code SphU.entry(resourceName, EntryType.OUT)} 会依次过 FlowSlot 和 DegradeSlot，
     * 所以这条规则不需要任何新的执行路径或线程池就能生效，被拒时抛的 {@code FlowException}
     * 也走熔断已有的 {@code BlockException} 分支——直接 fallback，且不 {@code Tracer.trace}。
     *
     * <p>并发计数的语义是「同时最多 count 个」：{@code StatisticSlot} 先 {@code fireEntry}
     * 过完流控再 {@code increaseThreadNum}，所以判定时当前请求还没被计入，额度 32 表示放行到
     * 第 32 个并发、拒绝第 33 个。检查和计数本身不是原子操作，故同一资源的 entry 阶段
     * 由 {@code EntryAdmission} 串行化；到达业务 supplier 或 fallback 前立即释放锁，
     * 不持锁执行 HTTP。拒绝仍由 Sentinel 产生，原生 block/RT/exception 指标保持有效。
     *
     * <p>{@code create(id)} 是每次 Feign 调用都会进的路径（父类只缓存 SentinelCircuitBreaker
     * 本身），而 {@code FlowRuleManager.loadRules} 会整体替换全局规则表，所以这里用
     * {@code bulkheadInstalledResources} 保证每个资源只装一次，并对合并动作加锁——两个资源
     * 首次并发装载时，不加锁的「读全量 + 加一条 + 写回」会互相覆盖，丢掉的那条不会报错，
     * 只是这个下游永远没有隔离舱。
     */
    private void installBulkheadRule(String id) {
        if (!bulkheadProperties.isEnabled() || id == null || id.isBlank()) {
            return;
        }
        if (bulkheadInstalledResources.contains(id)) {
            return;
        }
        FlowRule rule = new FlowRule(id);
        rule.setGrade(RuleConstant.FLOW_GRADE_THREAD);
        rule.setCount(bulkheadProperties.resolveMaxConcurrentCalls(id));
        synchronized (bulkheadInstalledResources) {
            if (bulkheadInstalledResources.contains(id)) {
                return;
            }
            List<FlowRule> rules = new ArrayList<>(FlowRuleManager.getRules());
            // 只清掉本资源的旧并发规则；QPS 规则和别的资源一律不动
            rules.removeIf(existing -> id.equals(existing.getResource())
                    && existing.getGrade() == RuleConstant.FLOW_GRADE_THREAD);
            rules.add(rule);
            FlowRuleManager.loadRules(rules);
            // 规则可见后才发布完成标记，首次并发 create 不能在装载完成前绕过隔离舱。
            bulkheadInstalledResources.add(id);
        }
    }

    private static final class BusinessAwareCircuitBreaker implements CircuitBreaker {
        private final String resource;
        private final CircuitBreaker delegate;
        private final ReentrantLock admissionLock;

        private BusinessAwareCircuitBreaker(String resource, CircuitBreaker delegate, ReentrantLock admissionLock) {
            this.resource = resource;
            this.delegate = delegate;
            this.admissionLock = admissionLock;
        }

        @Override
        public <T> T run(Supplier<T> toRun, Function<Throwable, T> fallback) {
            BusinessFailure businessFailure = new BusinessFailure();
            try (EntryAdmission admission = new EntryAdmission(admissionLock)) {
                // Sentinel traces every exception it sees. Carry business/client rejections through the
                // delegate as a normal result, then rethrow after the Sentinel entry exits.
                T result = delegate.run(() -> {
                    admission.close();
                    try {
                        return toRun.get();
                    } catch (FeignException exception) {
                        if (isBusinessRejection(exception)) {
                            if (exception.status() == 429) {
                                FoodOrderSentinelCircuitBreakerStats.markCurrentEntryRateLimited();
                            }
                            businessFailure.exception = exception;
                            return null;
                        }
                        throw exception;
                    }
                }, throwable -> {
                    admission.close();
                    logIfBulkheadRejection(throwable);
                    return fallback.apply(throwable);
                });
                if (businessFailure.exception != null) {
                    throw businessFailure.exception;
                }
                return result;
            } catch (NoFallbackAvailableException exception) {
                throw new BusinessException(503, DOWNSTREAM_UNAVAILABLE_MESSAGE);
            }
        }

        private static boolean isBusinessRejection(FeignException exception) {
            int status = exception.status();
            return status >= 400 && status < 500 && status != 408;
        }

        /**
         * 隔离舱拒绝和熔断打开走的是同一条 fallback 路径，日志里长得一模一样，但处置完全不同：
         * 前者是「本服务对这个下游的并发额度用满了」（下游可能还好着，本服务线程已经被它占了
         * {@code count} 个），后者是「下游已经被判定为不可用」。不把这两者分开，值班只能看到
         * 一片 503 而无从判断该扩容、该调额度、还是该去看下游。
         *
         * <p>没有引入 Micrometer 计数器是刻意的：common 目前不依赖 micrometer，为一条计数把它
         * 加进全部 13 个服务不划算。真要看曲线，Sentinel 自己的 {@code ClusterNode#blockQps}
         * 已经按资源统计了被拒量。
         */
        private void logIfBulkheadRejection(Throwable throwable) {
            if (throwable instanceof FlowException) {
                log.warn("下游并发隔离舱已满，请求被拒: resource={}", resource);
            }
        }
    }

    /** Sentinel's synchronous entry has finished before either callback executes. */
    private static final class EntryAdmission implements AutoCloseable {
        private ReentrantLock lock;

        private EntryAdmission(ReentrantLock lock) {
            this.lock = lock;
            if (lock != null) {
                lock.lock();
            }
        }

        @Override
        public void close() {
            if (lock != null) {
                ReentrantLock held = lock;
                lock = null;
                held.unlock();
            }
        }
    }

    private static final class BusinessFailure {
        private FeignException exception;
    }
}
