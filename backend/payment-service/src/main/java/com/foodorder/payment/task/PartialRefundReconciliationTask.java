package com.foodorder.payment.task;

import com.foodorder.payment.service.impl.RefundReconciliationService;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** 只读核对在远程调用后保存报告，沿用对账任务分布式锁防止重复扫描。 */
@Component
public class PartialRefundReconciliationTask {
    private final RefundReconciliationService service;

    public PartialRefundReconciliationTask(RefundReconciliationService service) {
        this.service = service;
    }

    @Scheduled(fixedDelay = 60_000)
    @SchedulerLock(
            name = "partialRefundReconciliationTask",
            lockAtMostFor = "PT10M",
            lockAtLeastFor = "PT50S")
    public void reconcile() {
        service.scan(5);
    }
}
