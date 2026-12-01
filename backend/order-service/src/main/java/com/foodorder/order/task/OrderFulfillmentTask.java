package com.foodorder.order.task;

import com.foodorder.order.service.impl.OrderFulfillmentCoordinator;
import org.springframework.stereotype.Component;
import org.springframework.scheduling.annotation.Scheduled;
import java.time.Clock;
import java.time.LocalDateTime;

/** 每单仅操作本地数据库；行锁和版本保证多实例执行时只提交一次，外部效果由 Outbox 恢复。 */
@Component
@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(
        prefix = "foodorder.order.scheduling",
        name = "enabled",
        havingValue = "true",
        matchIfMissing = true)
public class OrderFulfillmentTask {
    private final OrderFulfillmentCoordinator fulfillment;
    private final Clock clock;

    public OrderFulfillmentTask(OrderFulfillmentCoordinator fulfillment, Clock clock) {
        this.fulfillment = fulfillment;
        this.clock = clock;
    }

    @Scheduled(
            fixedDelay = 60000,
            scheduler = com.foodorder.order.config.OrderSchedulingConfig.LIFECYCLE_TASK_SCHEDULER)
    public void run() {
        fulfillment.runTimers(LocalDateTime.ofInstant(clock.instant(), clock.getZone()));
    }
}
