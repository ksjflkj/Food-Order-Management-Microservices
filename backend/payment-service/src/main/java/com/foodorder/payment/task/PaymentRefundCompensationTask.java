package com.foodorder.payment.task;

import com.foodorder.payment.service.PaymentService;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** 自主回查结果未知的退款，并以原幂等键安全补偿。 */
@Component
public class PaymentRefundCompensationTask {
    private static final int DEFAULT_BATCH_SIZE = 50;

    private final PaymentService paymentService;

    public PaymentRefundCompensationTask(PaymentService paymentService) {
        this.paymentService = paymentService;
    }

    @Scheduled(
            initialDelayString = "${foodorder.payment.refund-compensation-initial-delay-ms:10000}",
            fixedDelayString = "${foodorder.payment.refund-compensation-delay-ms:60000}"
    )
    @SchedulerLock(name = "payment-refund-compensation",
            lockAtMostFor = "PT10M", lockAtLeastFor = "PT50S")
    public void retryRefunds() {
        paymentService.retryRefunds(DEFAULT_BATCH_SIZE);
    }
}
