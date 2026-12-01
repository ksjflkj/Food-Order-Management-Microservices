package com.foodorder.payment.metrics;

import com.foodorder.payment.mapper.PaymentReconcileRecordMapper;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;

/**
 * 钱包支付对账差异的待处置积压量（台账 R-4 的告警口径）。
 *
 * <p>R-4 的原始风险陈述是「异常金额流水会被静默放行为有效支付，<b>无人告警</b>」。对账服务
 * 已经让差异落库并补审计事件，但那两样都是「事件」——只在结论首次出现或发生变化时产生一条。
 * 一笔差异被发现后长期无人处置，事件流里是安静的，报告表里却一直躺着。缺口正在这里：
 * 需要一个能拿去配阈值告警的<b>存量</b>指标，回答「现在还欠着多少笔没人管」。
 *
 * <p>刻意做成 gauge 而不是在对账循环里 {@code counter.increment()}：计数器只反映本进程自启动
 * 以来发现的增量，重启归零、多实例各记一份，而差异的处置是人工的、跨天的——待处置量本质是
 * 一个当前状态，只能每次抹取时从表里现数。
 *
 * <p>读失败报 NaN 而不是 0：0 的语义是「已经查过了，没有差异」，那是最危险的谎——数据库读不动
 * 的时候恰恰最需要有人来看，此时报平安会让告警在故障期间自动静音。NaN 让告警规则自己判定
 * 数据缺失，与 {@link PaymentRefundMetrics} 的取舍一致。
 */
@Component
public class PaymentReconcileMetrics {
    static final String DIFFERENCE_BACKLOG_METRIC = "foodorder.payment.reconcile.difference.backlog";

    private final PaymentReconcileRecordMapper reconcileRecordMapper;

    public PaymentReconcileMetrics(PaymentReconcileRecordMapper reconcileRecordMapper, MeterRegistry meterRegistry) {
        this.reconcileRecordMapper = reconcileRecordMapper;
        Gauge.builder(DIFFERENCE_BACKLOG_METRIC, this, PaymentReconcileMetrics::readDifferenceBacklog)
                .description("Wallet payment reconciliation differences awaiting manual disposition")
                .register(meterRegistry);
    }

    private double readDifferenceBacklog() {
        try {
            Long count = reconcileRecordMapper.countDifferenceBacklog();
            return count == null ? 0D : count.doubleValue();
        } catch (RuntimeException ignoredException) {
            return Double.NaN;
        }
    }
}
