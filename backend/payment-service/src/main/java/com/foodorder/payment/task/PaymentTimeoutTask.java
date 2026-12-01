package com.foodorder.payment.task;

import com.foodorder.payment.service.PaymentService;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

/**
 * 关闭超时未支付的支付单。
 *
 * <p>关单本身的状态迁移按状态和尝试号校验，旧扫描不能改写重开后的支付尝试。
 * 需要锁的是关单**之前**那次钱包对账：{@code findWalletDebit}
 * 按幂等键回查钱包流水，用来区分"用户从未扣款"与"钱已扣但进程在 CAS 前崩溃"。
 * 这个查询在 CAS 之前，因此每轮只按稳定顺序处理固定批次，避免积压量直接放大为钱包调用风暴。
 */
@Component
public class PaymentTimeoutTask {
    private final PaymentService paymentService;

    public PaymentTimeoutTask(PaymentService paymentService) {
        this.paymentService = paymentService;
    }

    /**
     * {@code lockAtMostFor} 取 10 分钟：每轮最多处理 50 单，但每单仍可能包含钱包远程调用，
     * 因此上限给得比通知补偿更宽。极端下游超时时一轮仍可能超过锁时长，届时另一实例会接力；
     * 关单与对账推进均有 CAS/幂等保护，接受少量重复调用以避免故障实例长时间阻塞整个任务。
     *
     * <p>{@code lockAtLeastFor} 取 50 秒（略小于 60 秒间隔）：无到期单时任务瞬间结束，
     * 不设下限则多实例退化为轮流扫库。
     */
    @Scheduled(fixedDelay = 60_000)
    @SchedulerLock(name = "payment-timeout-close",
            lockAtMostFor = "PT10M", lockAtLeastFor = "PT50S")
    public void closeTimeoutPayments() {
        paymentService.closeTimeoutPayments(LocalDateTime.now());
    }
}
