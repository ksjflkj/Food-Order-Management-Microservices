package com.foodorder.payment.task;

import com.foodorder.payment.service.impl.PaymentReconciliationService;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 钱包支付三方对账的调度入口（台账 R-4）。
 *
 * <p>与其他补偿任务的区别：补偿任务推进的是**已知处于异常态**的记录，本任务扫的是
 * 一切正常的 PAID 余额支付单——差异是被"查出来"的，不是被标记出来的。因此它是唯一会
 * 为健康流量产生远程调用的定时任务，批量必须有上限。
 *
 * <p>好在检查结果一旦为 MATCHED 就是终态（PAID 支付单的金额与钱包流水都不可变），
 * 候选扫描用 anti-join 排除已对平的记录，所以远程调用量正比于新增成交量而非存量。
 */
@Component
public class PaymentReconciliationTask {
    private static final int DEFAULT_BATCH_SIZE = 50;

    private final PaymentReconciliationService reconciliationService;

    public PaymentReconciliationTask(PaymentReconciliationService reconciliationService) {
        this.reconciliationService = reconciliationService;
    }

    /**
     * 锁在这里买的是"别把对账调用乘以实例数"：候选扫描与结论落库之间隔着两次远程调用，
     * 多实例会各自扫到同一批候选并各自把请求打出去。行级的 {@code uk_pay_no_attempt}
     * 只能保证报告不出现重复行，管不住重复调用。
     *
     * <p>{@code lockAtMostFor} 取 10 分钟，与超时关单一致：一轮最多 50 笔、每笔两次 Feign
     * 调用（默认 60s 读超时），极端情况下仍可能超时，届时由另一实例接力——重跑是安全的，
     * 对账只读不改业务状态，重复结论会覆盖成同一行。
     *
     * <p>{@code lockAtLeastFor} 取 50 秒（略小于 60 秒间隔）：无候选时一轮只有一次索引扫描、
     * 瞬间结束，不设下限则多实例退化为轮流扫库。
     */
    @Scheduled(fixedDelay = 60_000)
    @SchedulerLock(name = "payment-reconciliation",
            lockAtMostFor = "PT10M", lockAtLeastFor = "PT50S")
    public void reconcileWalletPayments() {
        reconciliationService.reconcileWalletPayments(DEFAULT_BATCH_SIZE);
    }
}
