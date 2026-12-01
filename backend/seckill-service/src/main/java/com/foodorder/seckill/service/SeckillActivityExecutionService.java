package com.foodorder.seckill.service;

import com.foodorder.seckill.config.SeckillProperties;
import com.foodorder.seckill.constant.SeckillStatus;
import com.foodorder.seckill.entity.SeckillActivity;
import com.foodorder.seckill.mapper.SeckillActivityMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;

@Service
@Slf4j
public class SeckillActivityExecutionService {
    private final Clock clock;
    private final SeckillActivityMapper activityMapper;
    private final SeckillActivityCacheService cacheService;
    private final SeckillActivityLifecycleTransactionService transactionService;
    private final SeckillProperties properties;
    private final SeckillTerminationIntentProcessor terminationProcessor;

    @org.springframework.beans.factory.annotation.Autowired
    public SeckillActivityExecutionService(Clock clock, SeckillActivityMapper activityMapper,
                                           SeckillActivityCacheService cacheService,
                                           SeckillActivityLifecycleTransactionService transactionService,
                                           SeckillProperties properties,
                                           SeckillTerminationIntentProcessor terminationProcessor) {
        this.clock = clock;
        this.activityMapper = activityMapper;
        this.cacheService = cacheService;
        this.transactionService = transactionService;
        this.properties = properties;
        this.terminationProcessor = terminationProcessor;
    }

    public SeckillActivityExecutionService(Clock clock, SeckillActivityMapper activityMapper,
            SeckillActivityCacheService cacheService, SeckillActivityLifecycleTransactionService transactionService,
            SeckillProperties properties) {
        this(clock, activityMapper, cacheService, transactionService, properties, null);
    }

    public void warmupBatch() {
        LocalDateTime now = LocalDateTime.now(clock);
        List<SeckillActivity> candidates = activityMapper.selectWarmupCandidates(
                now,
                properties.scheduleBatchSize(),
                properties.warmupMaxAttempts(),
                properties.warmupRetryBase().toSeconds(),
                properties.warmupRetryMax().toSeconds());
        for (SeckillActivity activity : candidates) {
            if (!"SUCCESS".equals(activity.getStockReservationStatus())) {
                continue;
            }
            try {
                warmOne(activity);
            } catch (RuntimeException ex) {
                log.error("Seckill lifecycle failure activityId={} operation=WARMUP version={}",
                        activity.getId(), activity.getVersion(), ex);
                reconcileQuietly(activity.getId());
            }
        }
    }

    private void warmOne(SeckillActivity activity) {
        try {
            cacheService.warmUp(activity, SeckillStatus.ACTIVITY_READY);
        } catch (SeckillActivityCacheService.TerminalCacheFenceException ex) {
            reconcileQuietly(activity.getId());
            return;
        } catch (RuntimeException ex) {
            LocalDateTime now = LocalDateTime.now(clock);
            String error = errorSummary(ex);
            if (transactionService.markWarmupFailedAndAudit(
                    activity.getId(), activity.getVersion(), error, now, properties.warmupMaxAttempts())
                    == SeckillActivityLifecycleTransactionService.MutationResult.CONFLICT) {
                reconcile(activity.getId());
            }
            return;
        }

        try {
            if (transactionService.markWarmupSuccessAndAudit(
                    activity.getId(), activity.getVersion(), LocalDateTime.now(clock))
                    == SeckillActivityLifecycleTransactionService.MutationResult.CONFLICT) {
                reconcile(activity.getId());
            }
        } catch (RuntimeException ex) {
            log.error("Seckill lifecycle failure activityId={} operation=WARMUP_COMMIT expected=APPROVED target=READY version={}",
                    activity.getId(), activity.getVersion(), ex);
            reconcileQuietly(activity.getId());
        }
    }

    public void startDueBatch() {
        LocalDateTime now = LocalDateTime.now(clock);
        if (terminationProcessor != null) terminationProcessor.processPendingBatch();
        recoverRunningCacheBatch(now);
        for (SeckillActivity activity : activityMapper.selectStartCandidates(now, properties.scheduleBatchSize())) {
            transition(activity, SeckillStatus.ACTIVITY_READY, SeckillStatus.ACTIVITY_RUNNING,
                    true, now);
        }
    }

    private void recoverRunningCacheBatch(LocalDateTime now) {
        List<SeckillActivity> candidates = activityMapper.selectRunningCacheCandidates(properties.scheduleBatchSize());
        if (candidates == null) return;
        for (SeckillActivity activity : candidates) {
            try {
                SeckillActivityCacheService.CacheState state = cacheService.inspect(activity.getId());
                if (state == SeckillActivityCacheService.CacheState.COMPLETE) {
                    confirmActivityStillCurrent(activity, now);
                } else if (state == SeckillActivityCacheService.CacheState.SNAPSHOT_MISSING_STOCK_PRESENT) {
                    if (confirmActivityStillCurrent(activity, now)) {
                        cacheService.warmUp(activity, SeckillStatus.ACTIVITY_RUNNING);
                    }
                } else if (state == SeckillActivityCacheService.CacheState.BOTH_MISSING
                        || state == SeckillActivityCacheService.CacheState.SNAPSHOT_PRESENT_STOCK_MISSING) {
                    cacheService.blockMissingStock(activity);
                    SeckillActivityLifecycleTransactionService.MutationResult result =
                            transactionService.terminateRunningOnCacheLoss(
                                    activity.getId(), activity.getVersion(), now);
                    if (result == SeckillActivityLifecycleTransactionService.MutationResult.CONFLICT) {
                        reconcile(activity.getId());
                    }
                }
            } catch (RuntimeException ex) {
                log.error("Seckill lifecycle failure activityId={} operation=RECOVER_RUNNING expected=RUNNING version={}",
                        activity.getId(), activity.getVersion(), ex);
                reconcileQuietly(activity.getId());
            }
        }
    }

    public void endDueBatch() {
        LocalDateTime now = LocalDateTime.now(clock);
        for (SeckillActivity activity : activityMapper.selectEndCandidates(now, properties.scheduleBatchSize())) {
            transition(activity, SeckillStatus.ACTIVITY_RUNNING, SeckillStatus.ACTIVITY_ENDED,
                    false, now);
        }
    }

    private void transition(SeckillActivity activity, String expected, String target,
                            boolean start, LocalDateTime now) {
        try {
            if (start && !prepareReadyCache(activity, now)) return;
            SeckillActivityCacheService.StatusTransition redis =
                    cacheService.transitionStatus(activity.getId(), expected, target);
            if (redis == SeckillActivityCacheService.StatusTransition.MISSING) {
                redis = recoverMissingForTransition(activity, expected, target, now);
                if (redis == null) return;
            }
            if (redis == SeckillActivityCacheService.StatusTransition.CONFLICT) {
                reconcile(activity.getId());
                return;
            }
            SeckillActivityLifecycleTransactionService.MutationResult changed = start
                    ? transactionService.startAndAudit(activity.getId(), activity.getVersion(), now)
                    : transactionService.endAndAudit(activity.getId(), activity.getVersion(), now);
            if (changed == SeckillActivityLifecycleTransactionService.MutationResult.CONFLICT) {
                reconcile(activity.getId());
            }
        } catch (RuntimeException ex) {
            log.error("Seckill lifecycle failure activityId={} operation={} expected={} target={} version={}",
                    activity.getId(), start ? "START" : "END", expected, target, activity.getVersion(), ex);
            reconcileQuietly(activity.getId());
        }
    }

    private boolean prepareReadyCache(SeckillActivity activity, LocalDateTime now) {
        SeckillActivityCacheService.CacheState state = cacheService.inspect(activity.getId());
        if (!confirmActivityStillCurrent(activity, now)) return false;
        if (state == SeckillActivityCacheService.CacheState.COMPLETE) return true;
        cacheService.warmUp(activity, SeckillStatus.ACTIVITY_READY);
        return true;
    }

    private SeckillActivityCacheService.StatusTransition recoverMissingForTransition(
            SeckillActivity activity, String expected, String target, LocalDateTime now) {
        SeckillActivityCacheService.CacheState state = cacheService.inspect(activity.getId());
        if (SeckillStatus.ACTIVITY_READY.equals(expected)) {
            if (!confirmActivityStillCurrent(activity, now)) return null;
            cacheService.warmUp(activity, SeckillStatus.ACTIVITY_READY);
            return cacheService.transitionStatus(activity.getId(), expected, target);
        }
        if (SeckillStatus.ACTIVITY_RUNNING.equals(expected)
                && state == SeckillActivityCacheService.CacheState.SNAPSHOT_MISSING_STOCK_PRESENT) {
            if (!confirmActivityStillCurrent(activity, now)) return null;
            cacheService.warmUp(activity, SeckillStatus.ACTIVITY_RUNNING);
            return cacheService.transitionStatus(activity.getId(), expected, target);
        }
        if (SeckillStatus.ACTIVITY_RUNNING.equals(expected)) {
            cacheService.blockMissingStock(activity);
            SeckillActivityLifecycleTransactionService.MutationResult result =
                    transactionService.terminateRunningOnCacheLoss(activity.getId(), activity.getVersion(), now);
            if (result == SeckillActivityLifecycleTransactionService.MutationResult.CONFLICT) reconcile(activity.getId());
        }
        return null;
    }

    private boolean confirmActivityStillCurrent(SeckillActivity activity, LocalDateTime now) {
        if (activityMapper.touchLifecycleScan(
                activity.getId(), activity.getStatus(), activity.getVersion(), now) == 1) {
            return true;
        }
        reconcile(activity.getId());
        return false;
    }

    private void reconcile(Long activityId) {
        SeckillActivity latest = activityMapper.selectById(activityId);
        if (latest != null) cacheService.forceStatus(activityId, latest.getStatus());
    }

    private void reconcileQuietly(Long activityId) {
        try { reconcile(activityId); }
        catch (RuntimeException ex) { log.error("Seckill Redis reconciliation failed activityId={}", activityId, ex); }
    }

    static String errorSummary(Throwable throwable) {
        String value = throwable.getMessage();
        if (value == null || value.isBlank()) value = throwable.getClass().getSimpleName();
        return value.length() <= 500 ? value : value.substring(0, 500);
    }
}
