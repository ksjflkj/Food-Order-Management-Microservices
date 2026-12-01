package com.foodorder.order.task;

import com.foodorder.order.service.impl.PickupCaseService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(
        prefix = "foodorder.order.scheduling",
        name = "enabled",
        havingValue = "true",
        matchIfMissing = true)
public class PickupCaseTask {
    private final PickupCaseService pickups;

    public PickupCaseTask(PickupCaseService pickups) {
        this.pickups = pickups;
    }

    @Scheduled(
            fixedDelayString = "${foodorder.order.fulfillment.pickup-case.scan-delay-ms:5000}",
            scheduler = com.foodorder.order.config.OrderSchedulingConfig.LIFECYCLE_TASK_SCHEDULER)
    public void scan() {
        pickups.runTimers(50);
    }
}
