package com.foodorder.seckill.service;

import com.foodorder.common.result.OutcomeStatus;
import com.foodorder.common.result.Result;
import com.foodorder.seckill.client.ProductInternalClient;
import com.foodorder.seckill.client.dto.SeckillStockReleaseRequestDTO;
import com.foodorder.seckill.client.dto.SeckillStockReservationDTO;
import com.foodorder.seckill.config.SeckillProperties;
import com.foodorder.seckill.entity.SeckillActivity;
import com.foodorder.seckill.mapper.SeckillActivityMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Objects;
import java.util.function.Supplier;

@Service
@Slf4j
public class SeckillActivityStockReleaseService {
    private static final String RESERVATION_PREFIX = "SECKILL_ACTIVITY_RESERVE_";
    private static final String RELEASE_PREFIX = "SECKILL_ACTIVITY_UNSOLD_";
    private static final String RELEASE_TYPE = "UNSOLD";

    private final SeckillActivityMapper activityMapper;
    private final SeckillOrderPersistenceService persistenceService;
    private final SeckillStockService stockService;
    private final ProductInternalClient productClient;
    private final Clock clock;
    private final TransactionTemplate transactionTemplate;
    private final Duration pendingReconcileDelay;

    @Autowired
    public SeckillActivityStockReleaseService(
            SeckillActivityMapper activityMapper,
            SeckillOrderPersistenceService persistenceService,
            SeckillStockService stockService,
            ProductInternalClient productClient,
            Clock clock,
            PlatformTransactionManager transactionManager,
            SeckillProperties properties) {
        this(activityMapper, persistenceService, stockService, productClient, clock,
                new TransactionTemplate(transactionManager), properties);
    }

    public SeckillActivityStockReleaseService(
            SeckillActivityMapper activityMapper,
            SeckillOrderPersistenceService persistenceService,
            SeckillStockService stockService,
            ProductInternalClient productClient,
            Clock clock) {
        this(activityMapper, persistenceService, stockService, productClient, clock,
                (TransactionTemplate) null, defaultProperties());
    }

    public SeckillActivityStockReleaseService(
            SeckillActivityMapper activityMapper,
            SeckillOrderPersistenceService persistenceService,
            SeckillStockService stockService,
            ProductInternalClient productClient,
            Clock clock,
            SeckillProperties properties) {
        this(activityMapper, persistenceService, stockService, productClient, clock,
                (TransactionTemplate) null, properties);
    }

    private SeckillActivityStockReleaseService(
            SeckillActivityMapper activityMapper,
            SeckillOrderPersistenceService persistenceService,
            SeckillStockService stockService,
            ProductInternalClient productClient,
            Clock clock,
            TransactionTemplate transactionTemplate,
            SeckillProperties properties) {
        this.activityMapper = activityMapper;
        this.persistenceService = persistenceService;
        this.stockService = stockService;
        this.productClient = productClient;
        this.clock = clock;
        this.transactionTemplate = transactionTemplate;
        this.pendingReconcileDelay = properties == null ? null : properties.pendingReconcileDelay();
    }

    private static SeckillProperties defaultProperties() {
        return new SeckillProperties(
                Duration.ofHours(6), 200.0, "seckill-order-topic", "seckill-consumer",
                "seckill-dlq-consumer", 1000, Duration.ZERO, 100);
    }

    public ReleaseOutcome releaseUnsold(Long activityId) {
        if (activityId == null || activityId <= 0) return ReleaseOutcome.NOT_ELIGIBLE;
        SeckillActivity observed = activityMapper.selectById(activityId);
        ReleaseOutcome initial = initialOutcome(observed, activityId);
        if (initial != null) return initial;

        boolean preStartTermination = "TERMINATED".equals(observed.getStatus())
                && activityMapper.countSuccessfulStarts(activityId) == 0L;
        StateSnapshot snapshot = null;
        if (!"CLOSED".equals(observed.getTerminalFenceStatus()) && !preStartTermination) {
            snapshot = loadRedisState(activityId);
            if (snapshot == null) {
                return ReleaseOutcome.RETRYABLE_STATE_MISSING;
            }
        }

        Preparation preparation = attemptRelease(activityId, preStartTermination, snapshot);
        if (preparation.outcome() == ReleaseOutcome.WAITING_FOR_TERMINAL_RESULTS
                && reconcilePendingReservations(activityId, observed)) {
            // 卡死的未决预留已收敛，刷新快照再判定一次；仍不齐则等待下一轮扫描重试。
            StateSnapshot refreshed = loadRedisState(activityId);
            if (refreshed != null) {
                preparation = attemptRelease(activityId, preStartTermination, refreshed);
            }
        }
        if (preparation.outcome() != null) return preparation.outcome();

        int quantity = preparation.quantity();
        String reservationNo = RESERVATION_PREFIX + activityId;
        SeckillStockReleaseRequestDTO request = new SeckillStockReleaseRequestDTO(
                RELEASE_PREFIX + activityId, RELEASE_TYPE, quantity);
        Result<SeckillStockReservationDTO> result;
        try {
            result = productClient.releaseUnsoldSeckillStock(reservationNo, request);
        } catch (RuntimeException failure) {
            throw new IllegalStateException("商品未售库存释放结果未知", failure);
        }
        requireMatchingResponse(result, preparation.activity(), reservationNo, quantity);

        return inTransaction(() -> markReleased(activityId, quantity));
    }

    /** snapshot 为 null 表示不走 Redis 状态的路径（预启动终止 / 栅栏已关闭），prepare 内自行处理。 */
    private Preparation attemptRelease(Long activityId, boolean preStartTermination, StateSnapshot snapshot) {
        SeckillMetrics metrics = snapshot == null ? null : snapshot.metrics();
        Integer redisStock = snapshot == null ? null : snapshot.redisStock();
        return inTransaction(() -> prepare(activityId, preStartTermination, metrics, redisStock));
    }

    private StateSnapshot loadRedisState(Long activityId) {
        if (!stockService.metricsExists(activityId)) {
            return null;
        }
        SeckillMetrics metrics = stockService.currentMetrics(activityId);
        Long currentStock = stockService.currentStock(activityId);
        if (currentStock == null || currentStock < 0 || currentStock > Integer.MAX_VALUE) {
            return null;
        }
        return new StateSnapshot(metrics, currentStock.intValue());
    }

    /**
     * 未决预留对账兜底（审查报告秒杀-中1）：历史上 result TTL 可能短于
     * MQ 计划退避窗口；当前默认已提升为 6h，启动校验已禁止过短配置。本通道仍处理存量键、
     * 迁移期配置以及长时间停机/积压等超出有限留存预算的异常状态丢失。
     * 补偿脚本对已过期 result 会返回 UNRESOLVED，预留无法到达终态，
     * {@code reservationCount != accepted + failedCount} 使未售释放被永久阻塞、商品库存被永久占用。
     *
     * <p>条件：活动结束已超过 pending-reconcile-delay（默认 12h，覆盖保守留存预算）。
     * 差额部分按「失败并归还库存」收敛——这些预留从未落库成订单（accepted 不含它们），
     * DB 侧从未扣减，归还后未售释放会把库存还给商家。CAS 之上再校验一次延迟窗口，
     * 与迟到的消费/补偿并发时放弃收敛、等下一轮扫描。
     */
    private boolean reconcilePendingReservations(Long activityId, SeckillActivity activity) {
        if (pendingReconcileDelay == null || !readyForPendingReconciliation(activity)) {
            return false;
        }
        if (!stockService.metricsExists(activityId)) {
            return false;
        }
        SeckillMetrics metrics = stockService.currentMetrics(activityId);
        long accepted = persistenceService.countAcceptedByActivity(activityId);
        long pending = metrics.reservationCount() - accepted - metrics.failedCount();
        if (pending <= 0) {
            return false;
        }
        boolean applied = stockService.reconcilePendingReservations(
                activityId, metrics.reservationCount(), metrics.failedCount(), pending);
        if (applied) {
            // 运营告警锚点：收敛意味着 MQ 链路在该活动上出过故障，需要人工复核重试配置与 DLQ 积压。
            log.warn("秒杀活动未决预留对账收敛: activityId={}, pending={}, reservationCount={}, accepted={}, failedCount={}",
                    activityId, pending, metrics.reservationCount(), accepted, metrics.failedCount());
        }
        return applied;
    }

    private boolean readyForPendingReconciliation(SeckillActivity activity) {
        LocalDateTime endTime = activity.getEndTime();
        return endTime != null && !now().isBefore(endTime.plus(pendingReconcileDelay));
    }

    private Preparation prepare(
            Long activityId,
            boolean preStartTermination,
            SeckillMetrics metrics,
            Integer redisStock) {
        SeckillActivity locked = activityMapper.selectByIdForUpdate(activityId);
        ReleaseOutcome lockedOutcome = initialOutcome(locked, activityId);
        if (lockedOutcome != null) return Preparation.outcome(lockedOutcome);
        if ("CLOSED".equals(locked.getTerminalFenceStatus())) {
            return persistedSnapshot(locked);
        }

        int quantity;
        if (preStartTermination && "TERMINATED".equals(locked.getStatus())) {
            quantity = requireQuantity(locked.getStockReservedQuantity(), locked);
        } else {
            if (metrics == null || redisStock == null) {
                return Preparation.outcome(ReleaseOutcome.RETRYABLE_STATE_MISSING);
            }
            long accepted = persistenceService.countAcceptedByActivity(activityId);
            if (metrics.reservationCount() != accepted + metrics.failedCount()) {
                return Preparation.outcome(ReleaseOutcome.WAITING_FOR_TERMINAL_RESULTS);
            }
            quantity = requireQuantity(redisStock, locked);
        }

        LocalDateTime now = now();
        if (activityMapper.closeTerminalFence(activityId, quantity, now) == 1) {
            locked.setTerminalFenceStatus("CLOSED");
            locked.setAvailableStock(quantity);
            return Preparation.ready(locked, quantity);
        }
        SeckillActivity winner = activityMapper.selectByIdForUpdate(activityId);
        ReleaseOutcome winnerOutcome = initialOutcome(winner, activityId);
        if (winnerOutcome != null) return Preparation.outcome(winnerOutcome);
        if (!"CLOSED".equals(winner.getTerminalFenceStatus())) {
            return Preparation.outcome(ReleaseOutcome.NOT_ELIGIBLE);
        }
        return persistedSnapshot(winner);
    }

    private Preparation persistedSnapshot(SeckillActivity activity) {
        return Preparation.ready(
                activity, requireQuantity(activity.getAvailableStock(), activity));
    }

    private ReleaseOutcome markReleased(Long activityId, int quantity) {
        if (activityMapper.markStockReleased(activityId, quantity, now()) == 1) {
            return ReleaseOutcome.RELEASED;
        }
        SeckillActivity current = activityMapper.selectByIdForUpdate(activityId);
        if (current != null && "RELEASED".equals(current.getStockReservationStatus())
                && Objects.equals(quantity, current.getStockReleasedQuantity())) {
            return ReleaseOutcome.ALREADY_RELEASED;
        }
        throw new IllegalStateException("商品未售库存已释放但本地回写失败");
    }

    private static ReleaseOutcome initialOutcome(SeckillActivity activity, Long activityId) {
        if (activity == null || !Objects.equals(activityId, activity.getId())) {
            return ReleaseOutcome.NOT_ELIGIBLE;
        }
        if ("RELEASED".equals(activity.getStockReservationStatus())) {
            return ReleaseOutcome.ALREADY_RELEASED;
        }
        if (!("ENDED".equals(activity.getStatus()) || "TERMINATED".equals(activity.getStatus()))
                || !"SUCCESS".equals(activity.getStockReservationStatus())
                || !("OPEN".equals(activity.getTerminalFenceStatus())
                    || "CLOSED".equals(activity.getTerminalFenceStatus()))) {
            return ReleaseOutcome.NOT_ELIGIBLE;
        }
        String expectedReservationNo = RESERVATION_PREFIX + activityId;
        if (!expectedReservationNo.equals(activity.getStockReservationNo())) {
            throw new IllegalStateException("活动库存预占业务键冲突");
        }
        return null;
    }

    private static int requireQuantity(Integer quantity, SeckillActivity activity) {
        Integer reserved = activity.getStockReservedQuantity();
        if (quantity == null || quantity < 0 || reserved == null || reserved < 0
                || quantity > reserved) {
            throw new IllegalStateException("活动库存释放数量无效");
        }
        return quantity;
    }

    private static void requireMatchingResponse(
            Result<SeckillStockReservationDTO> result,
            SeckillActivity activity,
            String reservationNo,
            int requestedQuantity) {
        SeckillStockReservationDTO response = result == null ? null : result.getData();
        if (result == null || result.getCode() < 200 || result.getCode() >= 300
                || result.getOutcome() == OutcomeStatus.UNKNOWN
                || response == null || response.getId() == null || response.getId() <= 0
                || !reservationNo.equals(response.getReservationNo())
                || !Objects.equals(activity.getId(), response.getActivityId())
                || !Objects.equals(activity.getDishId(), response.getDishId())
                || !Objects.equals(activity.getStockReservedQuantity(), response.getReservedQuantity())
                || response.getConsumedQuantity() == null || response.getConsumedQuantity() < 0
                || response.getReleasedQuantity() == null
                || response.getReleasedQuantity() < requestedQuantity
                || (long) response.getConsumedQuantity() + response.getReleasedQuantity()
                    > response.getReservedQuantity()
                || !"CLOSED".equals(response.getStatus())
                || response.getUnlimitedStock() == null) {
            throw new IllegalStateException("商品未售库存释放响应不匹配");
        }
    }

    private LocalDateTime now() {
        return LocalDateTime.now(clock).withNano(0);
    }

    private <T> T inTransaction(Supplier<T> action) {
        if (transactionTemplate == null) return action.get();
        T result = transactionTemplate.execute(status -> action.get());
        if (result == null) throw new IllegalStateException("库存释放事务未返回结果");
        return result;
    }

    private record StateSnapshot(SeckillMetrics metrics, Integer redisStock) { }

    private record Preparation(
            SeckillActivity activity, Integer quantity, ReleaseOutcome outcome) {
        private static Preparation ready(SeckillActivity activity, int quantity) {
            return new Preparation(activity, quantity, null);
        }

        private static Preparation outcome(ReleaseOutcome outcome) {
            return new Preparation(null, null, outcome);
        }
    }
}
