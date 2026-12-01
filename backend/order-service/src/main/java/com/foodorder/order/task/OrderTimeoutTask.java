package com.foodorder.order.task;

import com.foodorder.order.config.OrderSchedulingConfig;
import com.foodorder.order.service.OrderService;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

@Component
@ConditionalOnProperty(
        prefix = "foodorder.order.scheduling",
        name = "enabled",
        havingValue = "true",
        matchIfMissing = true
)
public class OrderTimeoutTask {
    private final OrderService orderService;

    public OrderTimeoutTask(OrderService orderService) {
        this.orderService = orderService;
    }

    @Scheduled(fixedDelay = 60_000, scheduler = OrderSchedulingConfig.LIFECYCLE_TASK_SCHEDULER)
    @SchedulerLock(name = "order-timeout-close", lockAtMostFor = "PT10M", lockAtLeastFor = "PT50S")
    public void cancelTimeoutPendingOrders() {
        orderService.cancelTimeoutPendingOrders(LocalDateTime.now());
    }

    @Scheduled(fixedDelay = 60_000, scheduler = OrderSchedulingConfig.LIFECYCLE_TASK_SCHEDULER)
    @SchedulerLock(name = "order-auto-complete", lockAtMostFor = "PT10M", lockAtLeastFor = "PT50S")
    public void autoCompleteReadyOrders() {
        orderService.autoCompleteReadyOrders(LocalDateTime.now());
    }
}
