package com.foodorder.gateway.metrics;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;

/**
 * 集群限流预算热刷新的结果计数。
 *
 * <p>为什么需要单独一条指标：{@code /actuator/refresh} 无论预算换没换上都返回 200 并列出变更的
 * key——它报的是「环境变了」，不是「预算生效了」。配错时运维会看到一个成功的响应，而网关仍在用
 * 旧额度跑，这个静默成功是刷新路径最危险的失败形态。所以 {@code rejected} 必须是一条能告警的
 * 序列，而不只是一行日志。
 *
 * <p>两条序列都在启动期就注册出来（值为 0）：靠命中才注册的话，「从来没刷新过」和「指标丢了」
 * 在 Prometheus 里长得一样，告警只能等第一次事故才开始工作。
 */
@Component
public class GatewayClusterRateLimitRefreshMetrics {
    public static final String REFRESH_METRIC = "foodorder.gateway.cluster.rate.limit.budget.refresh";
    /** 校验通过且预算确实变了。预算没变的刷新不计数，否则这条序列会被无关刷新冲成噪声。 */
    public static final String APPLIED = "applied";
    /** 校验没过，旧预算继续生效。这一条是告警的判据。 */
    public static final String REJECTED = "rejected";

    private final Counter applied;
    private final Counter rejected;

    public GatewayClusterRateLimitRefreshMetrics(MeterRegistry meterRegistry) {
        this.applied = counter(meterRegistry, APPLIED);
        this.rejected = counter(meterRegistry, REJECTED);
    }

    private static Counter counter(MeterRegistry meterRegistry, String outcome) {
        return Counter.builder(REFRESH_METRIC)
                .description("Gateway shared cluster rate-limit budget refresh outcomes")
                .tag("outcome", outcome)
                .register(meterRegistry);
    }

    public void applied() {
        applied.increment();
    }

    public void rejected() {
        rejected.increment();
    }
}
