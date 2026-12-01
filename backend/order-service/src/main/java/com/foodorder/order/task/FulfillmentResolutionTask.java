package com.foodorder.order.task;

import com.foodorder.order.service.impl.FulfillmentResolutionService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(
        prefix = "foodorder.order.scheduling",
        name = "enabled",
        havingValue = "true",
        matchIfMissing = true)
public class FulfillmentResolutionTask {
    private final FulfillmentResolutionService resolutions;

    public FulfillmentResolutionTask(FulfillmentResolutionService resolutions) {
        this.resolutions = resolutions;
    }

    @Scheduled(
            fixedDelayString = "${foodorder.order.fulfillment.resolution.scan-delay-ms:5000}",
            scheduler = com.foodorder.order.config.OrderSchedulingConfig.LIFECYCLE_TASK_SCHEDULER)
    public void scan() {
        resolutions.runTimers(50);
    }
}
