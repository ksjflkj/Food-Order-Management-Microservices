package com.foodorder.seckill.config;

import org.springframework.beans.factory.InitializingBean;
import org.springframework.stereotype.Component;

import java.time.Duration;

/** Fails startup when Redis retention can expire before the configured MQ retry budget. */
@Component
public class SeckillMqRetryBudgetValidator implements InitializingBean {
    private final SeckillProperties properties;

    public SeckillMqRetryBudgetValidator(SeckillProperties properties) {
        this.properties = properties;
    }

    @Override
    public void afterPropertiesSet() {
        Duration retryWindow = SeckillMqRetryBudget.RETENTION_BUDGET;
        if (properties.resultTtl().compareTo(retryWindow) < 0) {
            throw new IllegalStateException(
                    "foodorder.seckill.result-ttl must cover the MQ retry window of "
                            + retryWindow);
        }
        if (properties.pendingReconcileDelay().compareTo(retryWindow) < 0) {
            throw new IllegalStateException(
                    "foodorder.seckill.pending-reconcile-delay must cover the MQ retry window of "
                            + retryWindow);
        }
        if (properties.pendingReconcileDelay().compareTo(properties.stateRetention()) >= 0) {
            throw new IllegalStateException(
                    "foodorder.seckill.pending-reconcile-delay must be less than state-retention");
        }
    }
}
