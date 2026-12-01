package com.foodorder.order.task;

import com.foodorder.order.config.OrderSchedulingConfig;
import com.foodorder.order.service.impl.OrderQuoteCleanupService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(prefix = "foodorder.order.scheduling", name = "enabled", havingValue = "true", matchIfMissing = true)
public class OrderQuoteCleanupTask {
    private final OrderQuoteCleanupService cleanup;
    public OrderQuoteCleanupTask(OrderQuoteCleanupService cleanup) { this.cleanup = cleanup; }

    // 行锁和 SKIP LOCKED 已保证多实例互斥；清理不调用远程服务，不使用覆盖整轮的调度锁。
    @Scheduled(fixedDelay = 60_000, scheduler = OrderSchedulingConfig.LIFECYCLE_TASK_SCHEDULER)
    public void cleanupExpiredQuotes() { cleanup.cleanupExpiredQuotes(100); }
}
