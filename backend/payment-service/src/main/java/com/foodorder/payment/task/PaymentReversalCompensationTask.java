package com.foodorder.payment.task;

import com.foodorder.payment.service.PaymentService;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class PaymentReversalCompensationTask {
    private static final int DEFAULT_BATCH_SIZE = 50;

    private final PaymentService paymentService;

    public PaymentReversalCompensationTask(PaymentService paymentService) {
        this.paymentService = paymentService;
    }

    @Scheduled(fixedDelay = 60_000)
    @SchedulerLock(name = "payment-reversal-compensation",
            lockAtMostFor = "PT10M", lockAtLeastFor = "PT50S")
    public void retryReversals() {
        paymentService.retryReversals(DEFAULT_BATCH_SIZE);
    }
}
