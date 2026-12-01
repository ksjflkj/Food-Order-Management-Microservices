package com.foodorder.seckill.task;

import com.foodorder.seckill.config.SeckillProperties;
import com.foodorder.seckill.entity.SeckillActivity;
import com.foodorder.seckill.mapper.SeckillActivityMapper;
import com.foodorder.seckill.service.SeckillActivityStockReservationService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;

/** Bounded, row-isolated scanner for activity-level Product stock reservations. */
@Component
@Slf4j
public class SeckillActivityStockReservationTask {

    private final SeckillActivityMapper activityMapper;
    private final SeckillActivityStockReservationService reservationService;
    private final SeckillProperties properties;
    private final Clock clock;

    @Autowired
    public SeckillActivityStockReservationTask(
            SeckillActivityMapper activityMapper,
            SeckillActivityStockReservationService reservationService,
            SeckillProperties properties,
            Clock clock) {
        this.activityMapper = activityMapper;
        this.reservationService = reservationService;
        this.properties = properties;
        this.clock = clock;
    }

    public SeckillActivityStockReservationTask(
            SeckillActivityMapper activityMapper,
            SeckillActivityStockReservationService reservationService,
            SeckillProperties properties) {
        this(activityMapper, reservationService, properties, Clock.systemDefaultZone());
    }

    public void reserveStockBatch() {
        List<SeckillActivity> candidates;
        try {
            candidates = activityMapper.selectStockReservationCandidates(
                    LocalDateTime.now(clock), properties.stockReservationBatchSize(),
                    properties.stockReservationMaxAttempts());
        } catch (RuntimeException ex) {
            log.error("Unexpected seckill stock reservation scan failure", ex);
            return;
        }
        if (candidates == null) return;
        for (SeckillActivity activity : candidates) {
            if (activity == null || activity.getId() == null) continue;
            try {
                reservationService.process(activity.getId());
            } catch (RuntimeException ex) {
                log.error("Seckill stock reservation failed activityId={}", activity.getId(), ex);
            }
        }
    }

    public void processPendingBatch() {
        reserveStockBatch();
    }

    public void runBatch() {
        reserveStockBatch();
    }
}
