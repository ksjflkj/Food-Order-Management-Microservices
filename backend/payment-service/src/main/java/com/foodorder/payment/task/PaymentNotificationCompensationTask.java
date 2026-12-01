package com.foodorder.payment.task;

import com.foodorder.payment.service.PaymentService;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 补发未送达的支付/退款通知。
 *
 * <p>这是全仓少数**真正**需要分布式锁的定时任务：{@code compensateNotifications} 先 SELECT
 * 出一批 notify_status 未成功的记录，然后逐条发起远程 {@code markPaid}/{@code markRefunded}，
 * 领取动作（{@code markPaymentNotifySuccess}）发生在远程调用**之后**。多实例下每个实例都会
 * 扫到同一批记录并各自把请求打出去，order-service 收到 N 份重复通知、payment_callback_log
 * 也记 N 份。
 *
 * <p>后果是**量级**而非正确性：下游 {@code markPaidByPayment} 对已 PAID 的订单直接 return，
 * 状态不会被改坏。所以这把锁买的是"别把冗余远程调用乘以实例数"，不是在补一个数据一致性缺口。
 */
@Component
public class PaymentNotificationCompensationTask {
    private static final int DEFAULT_BATCH_SIZE = 50;

    private final PaymentService paymentService;

    public PaymentNotificationCompensationTask(PaymentService paymentService) {
        this.paymentService = paymentService;
    }

    /**
     * {@code lockAtMostFor} 取 5 分钟：一轮最多处理 50 条，每条一次远程调用，Feign 未配超时
     * 走默认（10s 连接 / 60s 读）。取值必须**大于**最坏一轮耗时，否则锁会在任务仍在跑时到期、
     * 另一实例进来并发执行，等于没锁；同时也不能太大，进程崩溃后这段时间内没人能接手补偿。
     *
     * <p>{@code lockAtLeastFor} 取 4 秒（略小于 5 秒扫描间隔）：任务空跑时执行极快，
     * 不设下限的话锁会立刻释放，多实例退化成轮流高频扫库。
     */
    @Scheduled(
            initialDelayString = "${foodorder.payment.notification-initial-delay-ms:1000}",
            fixedDelayString = "${foodorder.payment.notification-delay-ms:5000}"
    )
    @SchedulerLock(name = "payment-notification-compensation",
            lockAtMostFor = "PT5M", lockAtLeastFor = "PT4S")
    public void compensateNotifications() {
        paymentService.compensateNotifications(DEFAULT_BATCH_SIZE);
    }
}
