package com.foodorder.payment.task;

import com.foodorder.payment.service.impl.PaymentPartialRefundService;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class PaymentPartialRefundRecoveryTask {
    private final PaymentPartialRefundService service;
    public PaymentPartialRefundRecoveryTask(PaymentPartialRefundService service) { this.service = service; }
    @Scheduled(initialDelayString = "${foodorder.payment.refund-v2-initial-delay-ms:10000}",
            fixedDelayString = "${foodorder.payment.refund-v2-delay-ms:10000}")
    public void recover() { service.recover(50); }
}
