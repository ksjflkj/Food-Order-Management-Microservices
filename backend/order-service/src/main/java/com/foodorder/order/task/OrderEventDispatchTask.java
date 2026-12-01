package com.foodorder.order.task;

import com.foodorder.order.config.OrderSchedulingConfig;
import com.foodorder.order.service.impl.OrderEventDispatchTrigger;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(
        prefix = "foodorder.order.scheduling",
        name = "enabled",
        havingValue = "true",
        matchIfMissing = true
)
public class OrderEventDispatchTask {
    private static final long FALLBACK_DELAY_MILLIS = 5_000L;

    private final OrderEventDispatchTrigger dispatchTrigger;

    public OrderEventDispatchTask(OrderEventDispatchTrigger dispatchTrigger) {
        this.dispatchTrigger = dispatchTrigger;
    }

    @Scheduled(
            fixedDelay = FALLBACK_DELAY_MILLIS,
            scheduler = OrderSchedulingConfig.LIFECYCLE_TASK_SCHEDULER
    )
    public void dispatchDueEvents() {
        dispatchTrigger.requestScheduledDispatch();
    }
}
