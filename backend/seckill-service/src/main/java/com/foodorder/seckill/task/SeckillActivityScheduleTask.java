package com.foodorder.seckill.task;

import com.foodorder.seckill.service.SeckillActivityExecutionService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@Slf4j
public class SeckillActivityScheduleTask {
    private final SeckillActivityExecutionService executionService;
    private final SeckillActivityStockReservationTask stockReservationTask;
    private final SeckillActivityStockReleaseTask stockReleaseTask;

    @org.springframework.beans.factory.annotation.Autowired
    public SeckillActivityScheduleTask(SeckillActivityExecutionService executionService,
                                       SeckillActivityStockReservationTask stockReservationTask,
                                       SeckillActivityStockReleaseTask stockReleaseTask) {
        this.executionService = executionService;
        this.stockReservationTask = stockReservationTask;
        this.stockReleaseTask = stockReleaseTask;
    }

    public SeckillActivityScheduleTask(SeckillActivityExecutionService executionService,
                                       SeckillActivityStockReservationTask stockReservationTask) {
        this(executionService, stockReservationTask, null);
    }

    public SeckillActivityScheduleTask(SeckillActivityExecutionService executionService) {
        this(executionService, null, null);
    }

    @Scheduled(fixedDelayString = "#{@environment.getProperty('foodorder.seckill.stock-reservation-scan-delay', T(java.time.Duration), T(java.time.Duration).ofSeconds(5)).toMillis()}")
    public void stockReservation() {
        if (stockReservationTask == null) return;
        try { stockReservationTask.reserveStockBatch(); }
        catch (RuntimeException ex) { log.error("Unexpected seckill stock reservation scan failure", ex); }
    }

    @Scheduled(fixedDelayString = "#{@environment.getProperty('foodorder.seckill.stock-release-scan-delay', T(java.time.Duration), T(java.time.Duration).ofSeconds(5)).toMillis()}")
    public void stockRelease() {
        if (stockReleaseTask == null) return;
        try { stockReleaseTask.releaseStockBatch(); }
        catch (RuntimeException ex) { log.error("Unexpected seckill stock release scan failure", ex); }
    }

    @Scheduled(fixedDelayString = "${foodorder.seckill.warmup-scan-delay:5000}")
    public void warmup() {
        try { executionService.warmupBatch(); }
        catch (RuntimeException ex) { log.error("Unexpected seckill warmup scan failure", ex); }
    }

    @Scheduled(fixedDelayString = "${foodorder.seckill.lifecycle-scan-delay:1000}")
    public void lifecycle() {
        try { executionService.startDueBatch(); }
        catch (RuntimeException ex) { log.error("Unexpected seckill start scan failure", ex); }
        try { executionService.endDueBatch(); }
        catch (RuntimeException ex) { log.error("Unexpected seckill end scan failure", ex); }
    }
}
