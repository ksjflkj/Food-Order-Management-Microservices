package com.foodorder.order.task;

import com.foodorder.order.service.impl.FulfillmentExceptionService;
import com.foodorder.order.service.impl.FulfillmentNoticeDispatcher;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(
        prefix = "foodorder.order.scheduling",
        name = "enabled",
        havingValue = "true",
        matchIfMissing = true)
public class FulfillmentExceptionTask {
    private final FulfillmentExceptionService exceptions;
    private final FulfillmentNoticeDispatcher notices;

    public FulfillmentExceptionTask(
            FulfillmentExceptionService exceptions, FulfillmentNoticeDispatcher notices) {
        this.exceptions = exceptions;
        this.notices = notices;
    }

    @Scheduled(
            fixedDelayString = "${foodorder.order.fulfillment.exceptions.scan-delay-ms:5000}",
            scheduler = com.foodorder.order.config.OrderSchedulingConfig.LIFECYCLE_TASK_SCHEDULER)
    public void scan() {
        exceptions.runTimers(50);
    }

    @Scheduled(
            fixedDelayString = "${foodorder.order.fulfillment.exceptions.notice-delay-ms:5000}",
            scheduler =
                    com.foodorder.order.config.OrderSchedulingConfig.FULFILLMENT_NOTICE_SCHEDULER)
    public void notices() {
        notices.dispatch(50);
    }
}
