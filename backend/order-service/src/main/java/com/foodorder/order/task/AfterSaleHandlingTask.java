package com.foodorder.order.task;

import com.foodorder.order.service.impl.AfterSaleHandlingCoordinator;
import com.foodorder.order.service.impl.AfterSaleHandlingNoticeDispatcher;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(
        prefix = "foodorder.order.scheduling",
        name = "enabled",
        havingValue = "true",
        matchIfMissing = true)
public class AfterSaleHandlingTask {
    private final AfterSaleHandlingCoordinator handling;
    private final AfterSaleHandlingNoticeDispatcher notices;

    public AfterSaleHandlingTask(
            AfterSaleHandlingCoordinator handling, AfterSaleHandlingNoticeDispatcher notices) {
        this.handling = handling;
        this.notices = notices;
    }

    @Scheduled(
            fixedDelayString = "${foodorder.order.after-sale.handling.scan-delay-ms:5000}",
            scheduler = com.foodorder.order.config.OrderSchedulingConfig.LIFECYCLE_TASK_SCHEDULER)
    public void timers() {
        handling.runTimers(50);
    }

    @Scheduled(
            fixedDelayString = "${foodorder.order.after-sale.handling.notice-delay-ms:5000}",
            scheduler = com.foodorder.order.config.OrderSchedulingConfig.AFTER_SALE_TASK_SCHEDULER)
    public void notices() {
        notices.dispatch(50);
    }
}
