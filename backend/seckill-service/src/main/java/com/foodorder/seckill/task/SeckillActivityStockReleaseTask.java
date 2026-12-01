package com.foodorder.seckill.task;

import com.foodorder.seckill.config.SeckillProperties;
import com.foodorder.seckill.entity.SeckillActivity;
import com.foodorder.seckill.mapper.SeckillActivityMapper;
import com.foodorder.seckill.service.ReleaseOutcome;
import com.foodorder.seckill.service.SeckillActivityStockReleaseService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
@Slf4j
public class SeckillActivityStockReleaseTask {

    private final SeckillActivityMapper activityMapper;
    private final SeckillActivityStockReleaseService releaseService;
    private final SeckillProperties properties;
    private long scanCursor;

    public SeckillActivityStockReleaseTask(
            SeckillActivityMapper activityMapper,
            SeckillActivityStockReleaseService releaseService,
            SeckillProperties properties) {
        this.activityMapper = activityMapper;
        this.releaseService = releaseService;
        this.properties = properties;
    }

    public synchronized void releaseStockBatch() {
        List<SeckillActivity> candidates;
        try {
            candidates = activityMapper.selectStockReleaseCandidates(
                    scanCursor, properties.stockReleaseBatchSize());
        } catch (RuntimeException failure) {
            log.error("Seckill activity stock release scan failed type={}",
                    failure.getClass().getSimpleName());
            return;
        }
        if (candidates == null) return;
        for (SeckillActivity activity : candidates) {
            if (activity == null || activity.getId() == null) continue;
            scanCursor = activity.getId();
            try {
                ReleaseOutcome outcome = releaseService.releaseUnsold(activity.getId());
                if (outcome == ReleaseOutcome.RETRYABLE_STATE_MISSING) {
                    log.warn("Seckill activity stock release state missing activityId={}",
                            activity.getId());
                }
            } catch (RuntimeException failure) {
                log.warn("Seckill activity stock release failed activityId={} type={}",
                        activity.getId(), failure.getClass().getSimpleName());
            }
        }
    }
}
