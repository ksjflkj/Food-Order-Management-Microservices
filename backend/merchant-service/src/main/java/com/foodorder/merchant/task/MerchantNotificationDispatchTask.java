package com.foodorder.merchant.task;

import com.foodorder.merchant.service.impl.MerchantNotificationDispatcher;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

@Component
public class MerchantNotificationDispatchTask {
    private static final int DEFAULT_BATCH_SIZE = 50;
    private static final long FALLBACK_DELAY_MILLIS = 5_000L;

    private final MerchantNotificationDispatcher dispatcher;

    public MerchantNotificationDispatchTask(MerchantNotificationDispatcher dispatcher) {
        this.dispatcher = dispatcher;
    }

    @Scheduled(fixedDelay = FALLBACK_DELAY_MILLIS)
    public void dispatchDueNotifications() {
        dispatcher.dispatchDueNotifications(LocalDateTime.now(), DEFAULT_BATCH_SIZE);
    }
}
