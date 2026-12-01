package com.foodorder.order.task;

import com.foodorder.order.service.impl.AfterSaleEffectDispatcher;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(
        prefix = "foodorder.order.scheduling",
        name = "enabled",
        havingValue = "true",
        matchIfMissing = true)
public class AfterSaleEffectRecoveryTask {
    private final AfterSaleEffectDispatcher dispatcher;

    public AfterSaleEffectRecoveryTask(AfterSaleEffectDispatcher dispatcher) {
        this.dispatcher = dispatcher;
    }

    @Scheduled(
            fixedDelayString = "${foodorder.order.after-sale.recovery-delay-ms:5000}",
            scheduler = com.foodorder.order.config.OrderSchedulingConfig.AFTER_SALE_TASK_SCHEDULER)
    public void recover() {
        dispatcher.dispatch(50);
    }
}
