package com.foodorder.seckill.service;

import com.foodorder.common.exception.BusinessException;
import com.foodorder.common.result.OutcomeStatus;
import com.foodorder.common.result.Result;
import com.foodorder.seckill.client.ProductInternalClient;
import com.foodorder.seckill.client.dto.SeckillStockReservationDTO;
import com.foodorder.seckill.config.SeckillProperties;
import com.foodorder.seckill.constant.SeckillMaterializeStatus;
import com.foodorder.seckill.constant.SeckillStatus;
import com.foodorder.seckill.dto.SeckillOrderReleaseDTO;
import com.foodorder.seckill.entity.SeckillActivity;
import com.foodorder.seckill.entity.SeckillOrder;
import com.foodorder.seckill.mapper.SeckillActivityMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Objects;
import java.util.function.Supplier;

@Service
public class SeckillOrderReleaseService {
    private static final String RELEASE_PREFIX = "SECKILL_ORDER_RELEASE_";
    private static final String REASON_CANCELLED = "ORDER_CANCELLED";
    private static final String MODE_REOPEN = "REOPEN";
    private static final String MODE_PERMANENT = "PERMANENT";

    private final SeckillOrderPersistenceService persistenceService;
    private final ProductInternalClient productClient;
    private final SeckillStockService stockService;
    private final SeckillProperties properties;
    private final Clock clock;
    private final SeckillActivityMapper activityMapper;
    private final TransactionTemplate transactionTemplate;

    @Autowired
    public SeckillOrderReleaseService(
            SeckillOrderPersistenceService persistenceService,
            ProductInternalClient productClient,
            SeckillStockService stockService,
            SeckillProperties properties,
            Clock clock,
            SeckillActivityMapper activityMapper,
            PlatformTransactionManager transactionManager) {
        this(persistenceService, productClient, stockService, properties, clock,
                activityMapper, new TransactionTemplate(transactionManager));
    }

    public SeckillOrderReleaseService(
            SeckillOrderPersistenceService persistenceService,
            ProductInternalClient productClient,
            SeckillStockService stockService,
            SeckillProperties properties,
            Clock clock) {
        this(persistenceService, productClient, stockService, properties, clock,
                null, (TransactionTemplate) null);
    }

    private SeckillOrderReleaseService(
            SeckillOrderPersistenceService persistenceService,
            ProductInternalClient productClient,
            SeckillStockService stockService,
            SeckillProperties properties,
            Clock clock,
            SeckillActivityMapper activityMapper,
            TransactionTemplate transactionTemplate) {
        this.persistenceService = persistenceService;
        this.productClient = productClient;
        this.stockService = stockService;
        this.properties = properties;
        this.clock = clock;
        this.activityMapper = activityMapper;
        this.transactionTemplate = transactionTemplate;
    }

    @Transactional(rollbackFor = Exception.class)
    public void requestRelease(String seckillNo, SeckillOrderReleaseDTO request) {
        requireReleaseRequest(seckillNo, request);
        if (!(RELEASE_PREFIX + seckillNo).equals(request.releaseNo())) {
            throw new BusinessException("秒杀订单释放编号不匹配");
        }

        String mode = REASON_CANCELLED.equals(request.reason())
                ? MODE_REOPEN : MODE_PERMANENT;
        persistenceService.requestRelease(
                seckillNo, request.orderId(), request.reason(), mode, now());
        SeckillOrder stored = persistenceService.findBySeckillNo(seckillNo);
        requireStoredReleaseFact(stored, request.orderId(), request.reason(), mode);
    }

    public void process(SeckillOrder claimedOrder) {
        ClaimToken claim = claimToken(claimedOrder);
        if (claim == null) return;
        SeckillOrder order = persistenceService.findBySeckillNo(claim.seckillNo());
        if (!claim.equals(claimToken(order))) return;
        if (!isValidReleaseOrder(order)) {
            retryAndThrow(claim, "秒杀释放持久化事实不完整");
            return;
        }

        if (MODE_REOPEN.equals(order.getReleaseMode())) {
            reopenOrReleasePermanently(order, claim);
            return;
        }
        if (!MODE_PERMANENT.equals(order.getReleaseMode())) {
            retryAndThrow(claim, "秒杀释放模式不合法");
            return;
        }
        reverseAndComplete(order, claim);
    }

    private void reopenOrReleasePermanently(SeckillOrder order, ClaimToken claim) {
        String reservationNo = reservationNo(order);
        Result<SeckillStockReservationDTO> reopened;
        try {
            reopened = productClient.reopenSeckillReservation(
                    reservationNo, order.getSeckillNo());
        } catch (RuntimeException failure) {
            retryAndThrow(claim, "商品秒杀库存重新开放结果未知");
            return;
        }
        if (!isMatchingReservation(reopened, order, reservationNo, false)) {
            retryAndThrow(claim, "商品秒杀库存重新开放响应不匹配");
            return;
        }

        ReopenOutcome outcome;
        try {
            outcome = inTransaction(() -> completeReopenState(order, claim));
        } catch (RuntimeException failure) {
            retryAndThrow(claim, "秒杀活动库存重新开放未完成");
            return;
        }
        if (outcome == ReopenOutcome.REOPENED) return;
        reverseAndComplete(order, claim);
    }

    private ReopenOutcome completeReopenState(SeckillOrder order, ClaimToken claim) {
        LocalDateTime current = now();
        SeckillActivity activity = activityMapper == null
                ? null : activityMapper.selectByIdForUpdate(order.getActivityId());
        if (!canReopen(activity, current)) {
            stockService.markPermanentRelease(
                    order.getActivityId(), order.getUserId(), order.getSeckillNo(),
                    order.getQuantity(), current);
            return ReopenOutcome.PERMANENT;
        }

        SeckillCancellationResult result = stockService.cancelAndRestore(
                order.getActivityId(), order.getUserId(), order.getSeckillNo(),
                order.getQuantity(), current);
        if (result.status() == SeckillCancellationResult.Status.PERMANENT
                || result.status() == SeckillCancellationResult.Status.ALREADY_PERMANENT) {
            return ReopenOutcome.PERMANENT;
        }
        if (!(result.status() == SeckillCancellationResult.Status.REOPENED
                || result.status() == SeckillCancellationResult.Status.ALREADY_REOPENED)) {
            throw new IllegalStateException("秒杀取消 Redis 状态冲突");
        }
        if (activityMapper.restoreStockForCancellation(
                order.getActivityId(), order.getQuantity(), current) != 1) {
            throw new IllegalStateException("秒杀活动库存恢复失败");
        }
        if (!persistenceService.markReleaseSuccess(
                claim.id(), claim.retryCount(), claim.leaseUntil(), MODE_REOPEN, current)) {
            throw new IllegalStateException("秒杀释放租约已失效");
        }
        return ReopenOutcome.REOPENED;
    }

    private void reverseAndComplete(SeckillOrder order, ClaimToken claim) {
        String reservationNo = reservationNo(order);
        Result<SeckillStockReservationDTO> result;
        try {
            result = productClient.reverseSeckillReservation(
                    reservationNo, order.getSeckillNo());
        } catch (RuntimeException failure) {
            retryAndThrow(claim, "商品库存永久释放结果未知");
            return;
        }
        if (!isMatchingReservation(result, order, reservationNo, true)) {
            retryAndThrow(claim, "商品库存永久释放响应不匹配");
            return;
        }

        LocalDateTime current = now();
        try {
            stockService.markPermanentRelease(
                    order.getActivityId(), order.getUserId(), order.getSeckillNo(),
                    order.getQuantity(), current);
        } catch (RuntimeException failure) {
            retryAndThrow(claim, "秒杀永久释放 Redis 回写失败");
            return;
        }
        if (!persistenceService.markReleaseSuccess(
                claim.id(), claim.retryCount(), claim.leaseUntil(), MODE_PERMANENT, current)) {
            throw new IllegalStateException("秒杀释放租约已失效");
        }
    }

    private void retryAndThrow(ClaimToken claim, String error) {
        LocalDateTime finishedAt = now();
        LocalDateTime nextRetryTime = finishedAt.plus(retryDelay(claim.retryCount()));
        if (!persistenceService.markReleaseRetry(
                claim.id(), claim.retryCount(), claim.leaseUntil(),
                nextRetryTime, error, finishedAt)) {
            throw new IllegalStateException("秒杀释放租约已失效");
        }
        throw new IllegalStateException(error);
    }

    private Duration retryDelay(int retryCount) {
        long base = properties.releaseRetryBase().toMillis();
        long max = properties.releaseRetryMax().toMillis();
        long delay = base;
        for (int index = 0; index < retryCount && delay < max; index++) {
            delay = delay > max / 2 ? max : delay * 2;
        }
        return Duration.ofMillis(Math.min(delay, max));
    }

    private LocalDateTime now() {
        return LocalDateTime.now(clock).withNano(0);
    }

    private <T> T inTransaction(Supplier<T> action) {
        if (transactionTemplate == null) return action.get();
        T result = transactionTemplate.execute(status -> action.get());
        if (result == null) throw new IllegalStateException("秒杀释放事务未返回结果");
        return result;
    }

    private static boolean canReopen(SeckillActivity activity, LocalDateTime now) {
        return activity != null
                && SeckillStatus.ACTIVITY_RUNNING.equals(activity.getStatus())
                && activity.getEndTime() != null && activity.getEndTime().isAfter(now)
                && "OPEN".equals(activity.getTerminalFenceStatus())
                && "SUCCESS".equals(activity.getStockReservationStatus());
    }

    private static String reservationNo(SeckillOrder order) {
        return "SECKILL_ACTIVITY_RESERVE_" + order.getActivityId();
    }

    private static void requireReleaseRequest(
            String seckillNo, SeckillOrderReleaseDTO request) {
        if (!isTextWithin(seckillNo, 50)
                || request == null
                || !isPositive(request.orderId())
                || !isTextWithin(request.releaseNo(), 100)
                || !isTextWithin(request.reason(), 50)) {
            throw new BusinessException("秒杀订单释放请求不完整");
        }
    }

    private static void requireStoredReleaseFact(
            SeckillOrder order, Long orderId, String reason, String mode) {
        if (order == null) throw new BusinessException("秒杀订单不存在");
        if (!SeckillMaterializeStatus.SUCCESS.equals(order.getMaterializeStatus())) {
            throw new BusinessException("秒杀订单尚未物化，不能按业务订单释放");
        }
        if (!Objects.equals(orderId, order.getOrderId())) {
            throw new BusinessException("秒杀订单关联冲突");
        }
        boolean compatibleCompletedFallback = "SUCCESS".equals(order.getReleaseStatus())
                && MODE_REOPEN.equals(mode)
                && MODE_PERMANENT.equals(order.getReleaseMode());
        boolean compatibleLegacyRelease = "LEGACY_RELEASE".equals(order.getReleaseReason())
                && MODE_PERMANENT.equals(order.getReleaseMode());
        if (!(Objects.equals(reason, order.getReleaseReason()) || compatibleLegacyRelease)
                || !(Objects.equals(mode, order.getReleaseMode())
                    || compatibleCompletedFallback || compatibleLegacyRelease)) {
            throw new BusinessException("秒杀订单释放意图冲突");
        }
        if (!isPositive(order.getActivityId()) || !isPositive(order.getDishId())
                || !isTextWithin(order.getOrderNo(), 50)
                || order.getExpireTime() == null) {
            throw new BusinessException("秒杀订单物化关联不完整");
        }
        if (!("PENDING".equals(order.getReleaseStatus())
                || "FAILED".equals(order.getReleaseStatus())
                || "SUCCESS".equals(order.getReleaseStatus()))) {
            throw new BusinessException("秒杀订单释放意图写入失败");
        }
    }

    private static ClaimToken claimToken(SeckillOrder order) {
        if (order == null || !isPositive(order.getId())
                || !isTextWithin(order.getSeckillNo(), 50)
                || !("PENDING".equals(order.getReleaseStatus())
                    || "FAILED".equals(order.getReleaseStatus()))
                || order.getReleaseRetryCount() == null
                || order.getReleaseRetryCount() < 0
                || order.getReleaseNextRetryTime() == null) {
            return null;
        }
        return new ClaimToken(
                order.getId(), order.getSeckillNo(), order.getReleaseStatus(),
                order.getReleaseRetryCount(),
                order.getReleaseNextRetryTime().withNano(0));
    }

    private static boolean isValidReleaseOrder(SeckillOrder order) {
        if (!isPositive(order.getActivityId()) || !isPositive(order.getDishId())
                || !isPositive(order.getUserId())
                || !Integer.valueOf(1).equals(order.getQuantity())
                || !isTextWithin(order.getReleaseReason(), 50)
                || !isTextWithin(order.getReleaseMode(), 20)) {
            return false;
        }
        String prefix = "SK-" + order.getActivityId() + "-";
        if (!order.getSeckillNo().startsWith(prefix)
                || order.getSeckillNo().length() <= prefix.length()) {
            return false;
        }
        if (SeckillMaterializeStatus.SUCCESS.equals(order.getMaterializeStatus())) {
            return isPositive(order.getOrderId())
                    && isTextWithin(order.getOrderNo(), 50)
                    && order.getExpireTime() != null;
        }
        return SeckillMaterializeStatus.FAILED.equals(order.getMaterializeStatus())
                && MODE_PERMANENT.equals(order.getReleaseMode())
                && order.getMaterializeNextRetryTime() == null
                && order.getOrderId() == null
                && order.getOrderNo() == null
                && order.getExpireTime() == null;
    }

    private static boolean isMatchingReservation(
            Result<SeckillStockReservationDTO> result,
            SeckillOrder order,
            String reservationNo,
            boolean requireReleasedQuantity) {
        if (result == null || result.getCode() < 200 || result.getCode() >= 300
                || result.getOutcome() == OutcomeStatus.UNKNOWN) {
            return false;
        }
        SeckillStockReservationDTO response = result.getData();
        if (response == null || !isPositive(response.getId())
                || !reservationNo.equals(response.getReservationNo())
                || !Objects.equals(order.getActivityId(), response.getActivityId())
                || !Objects.equals(order.getDishId(), response.getDishId())
                || response.getReservedQuantity() == null
                || response.getReservedQuantity() <= 0
                || response.getConsumedQuantity() == null
                || response.getConsumedQuantity() < 0
                || response.getReleasedQuantity() == null
                || response.getReleasedQuantity() < 0
                || requireReleasedQuantity
                    && response.getReleasedQuantity() < order.getQuantity()
                || response.getConsumedQuantity() + response.getReleasedQuantity()
                    > response.getReservedQuantity()
                || !("ACTIVE".equals(response.getStatus())
                    || "CLOSED".equals(response.getStatus()))
                || response.getUnlimitedStock() == null) {
            return false;
        }
        return true;
    }

    private static boolean isPositive(Long value) {
        return value != null && value > 0;
    }

    private static boolean isTextWithin(String value, int maxLength) {
        return value != null && !value.isBlank() && value.length() <= maxLength;
    }

    private enum ReopenOutcome { REOPENED, PERMANENT }

    private record ClaimToken(
            Long id,
            String seckillNo,
            String status,
            int retryCount,
            LocalDateTime leaseUntil) {
    }
}
