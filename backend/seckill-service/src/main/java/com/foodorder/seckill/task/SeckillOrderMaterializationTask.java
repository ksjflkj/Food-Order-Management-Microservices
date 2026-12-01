package com.foodorder.seckill.task;

import com.foodorder.seckill.config.SeckillProperties;
import com.foodorder.seckill.entity.SeckillOrder;
import com.foodorder.seckill.service.SeckillOrderMaterializationProcessor;
import com.foodorder.seckill.service.SeckillOrderPersistenceService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;

@Component
@Slf4j
public class SeckillOrderMaterializationTask {

    private final SeckillOrderPersistenceService persistenceService;
    private final SeckillOrderMaterializationProcessor processor;
    private final SeckillProperties properties;
    private final Clock clock;

    public SeckillOrderMaterializationTask(
            SeckillOrderPersistenceService persistenceService,
            SeckillOrderMaterializationProcessor processor,
            SeckillProperties properties,
            Clock clock) {
        this.persistenceService = persistenceService;
        this.processor = processor;
        this.properties = properties;
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "#{@environment.getProperty('foodorder.seckill.materialize-scan-delay', T(java.time.Duration), T(java.time.Duration).ofSeconds(5)).toMillis()}")
    public void processPendingBatch() {
        for (int processed = 0; processed < properties.materializeBatchSize(); processed++) {
            LocalDateTime now = LocalDateTime.now(clock).withNano(0);
            List<SeckillOrder> claimed;
            try {
                claimed = persistenceService.claimMaterializationBatch(
                        now, now.plus(properties.materializeLeaseDuration()), 1);
            } catch (RuntimeException failure) {
                log.error("Seckill materialization scan failed type={}",
                        failure.getClass().getSimpleName());
                return;
            }
            if (claimed == null || claimed.isEmpty()) return;
            SeckillOrder order = claimed.get(0);
            if (order == null || order.getSeckillNo() == null) continue;
            try {
                processor.process(order);
            } catch (RuntimeException failure) {
                log.warn("Seckill materialization failed seckillNo={} type={}",
                        order.getSeckillNo(), failure.getClass().getSimpleName());
            }
        }
    }
}
