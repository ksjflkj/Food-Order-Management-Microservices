package com.foodorder.seckill.service;

import com.foodorder.common.exception.BusinessException;
import com.foodorder.common.result.OutcomeStatus;
import com.foodorder.common.result.Result;
import com.foodorder.seckill.client.MerchantInternalClient;
import com.foodorder.seckill.client.ProductInternalClient;
import com.foodorder.seckill.client.dto.MerchantSummaryDTO;
import com.foodorder.seckill.client.dto.ProductDishSnapshotDTO;
import com.foodorder.seckill.client.dto.SeckillStockReservationDTO;
import com.foodorder.seckill.client.dto.SeckillStockReserveRequestDTO;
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
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Supplier;

/** Coordinates the idempotent Product reservation and the local activity fact. */
@Service
@Slf4j
public class SeckillActivityStockReservationService {
    private static final String RESERVATION_NO_PREFIX = "SECKILL_ACTIVITY_RESERVE_";
    private static final int MAX_RESERVATION_NO_LENGTH = 80;
    private static final String APPROVED = "APPROVED";
    private static final String PENDING = "PENDING";
    private static final String FAILED = "FAILED";
    private static final String PROCESSING = "PROCESSING";
    private static final String SUCCESS = "SUCCESS";
    private static final String ACTIVE = "ACTIVE";

    private final SeckillActivityMapper activityMapper;
    private final ProductInternalClient productClient;
    private final MerchantInternalClient merchantClient;
    private final SeckillProperties properties;
    private final Clock clock;
    private final TransactionTemplate transactionTemplate;

    @Autowired
    public SeckillActivityStockReservationService(
            SeckillActivityMapper activityMapper,
            ProductInternalClient productClient,
            MerchantInternalClient merchantClient,
            SeckillProperties properties,
            Clock clock,
            PlatformTransactionManager transactionManager) {
        this.activityMapper = activityMapper;
        this.productClient = productClient;
        this.merchantClient = merchantClient;
        this.properties = properties;
        this.clock = clock;
        this.transactionTemplate = transactionManager == null
                ? null
                : new TransactionTemplate(transactionManager);
    }

    public SeckillActivityStockReservationService(
            SeckillActivityMapper activityMapper,
            ProductInternalClient productClient,
            MerchantInternalClient merchantClient,
            SeckillProperties properties) {
        this(activityMapper, productClient, merchantClient, properties, Clock.systemDefaultZone(), null);
    }

    public SeckillActivityStockReservationService(
            SeckillActivityMapper activityMapper,
            ProductInternalClient productClient,
            MerchantInternalClient merchantClient,
            SeckillProperties properties,
            Clock clock) {
        this(activityMapper, productClient, merchantClient, properties, clock, null);
    }

    public SeckillActivityStockReservationService(
            SeckillActivityMapper activityMapper,
            ProductInternalClient productClient,
            MerchantInternalClient merchantClient,
            Clock clock,
            SeckillProperties properties) {
        this(activityMapper, productClient, merchantClient, properties, clock, null);
    }

    /**
     * Claims one activity in a short transaction, calls Product outside the database
     * transaction, then finalizes through a claim-token CAS.
     */
    public void process(Long activityId) {
        if (activityId == null) return;
        Claim claim = claim(activityId);
        if (claim == null) return;
        String reservationNo;
        try {
            reservationNo = preflight(activityId, claim.activity());
            ProductDishSnapshotDTO dish = trustedDish(claim.activity());
            MerchantSummaryDTO merchant = trustedMerchant(claim.activity());
            validateTrustedSnapshot(claim.activity(), dish, merchant);

            SeckillStockReserveRequestDTO request = new SeckillStockReserveRequestDTO();
            request.setReservationNo(reservationNo);
            request.setActivityId(claim.activity().getId());
            request.setDishId(claim.activity().getDishId());
            request.setQuantity(claim.activity().getTotalStock());

            SeckillStockReservationDTO reservation = reserve(request);
            validateReservationResponse(request, reservation, dish);

            // Keep the trusted values on the object passed to the conditional mapper update.
            SeckillActivity snapshot = claim.activity();
            snapshot.setMerchantNameSnapshot(merchant.getShopName());
            snapshot.setDishNameSnapshot(dish.getName());
            snapshot.setDishImageSnapshot(dish.getImage());
            snapshot.setOriginalPriceSnapshot(dish.getPrice());
            snapshot.setTotalStock(request.getQuantity());
            int changed = inTransaction(() -> activityMapper.markStockReservationSuccess(
                    snapshot.getId(), claim.version(), claim.claimToken(), reservationNo,
                    snapshot, now()));
            if (changed != 1) {
                // A newer claim or a lifecycle fence owns the row. The remote call used
                // a stable reservation key, so the next owner can safely reconcile it.
                log.warn("秒杀库存预占回写被 fencing 拒绝 activityId={} claimToken={}",
                        activityId, claim.claimToken());
            } else {
                snapshot.setStockReservationStatus(SUCCESS);
                snapshot.setStockReservationClaimToken(null);
                snapshot.setStockReservationClaimUntil(null);
                snapshot.setVersion(claim.version() + 1);
            }
        } catch (AttemptFailure failure) {
            handleAttemptFailure(claim, failure);
            throw failure.toBusinessException();
        } catch (BusinessException failure) {
            markFailed(claim, failure.getMessage());
            throw failure;
        } catch (RuntimeException failure) {
            handleAttemptFailure(claim, AttemptFailure.unknown(sanitizeError(failure), failure));
            throw new BusinessException(503, sanitizeError(failure), OutcomeStatus.UNKNOWN);
        }
    }

    private Claim claim(Long activityId) {
        return inTransaction(() -> {
            SeckillActivity activity = activityMapper.selectByIdForUpdate(activityId);
            // The row lock may wait. Start the lease only after the lock is owned so
            // lock contention cannot consume or fully expire a freshly written lease.
            LocalDateTime now = now();
            if (activity == null || !claimable(activity, now)) return null;
            Integer version = activity.getVersion();
            if (version == null) {
                throw new BusinessException("活动版本无效");
            }
            String claimToken = UUID.randomUUID().toString();
            LocalDateTime claimUntil = now.plus(properties.stockReservationLeaseDuration());
            if (activityMapper.claimStockReservation(
                    activityId, version, claimToken, claimUntil, now,
                    properties.stockReservationMaxAttempts()) != 1) {
                return null;
            }
            activity.setStockReservationStatus(PROCESSING);
            activity.setStockReservationClaimToken(claimToken);
            activity.setStockReservationClaimUntil(claimUntil);
            activity.setStockReservationNextRetryTime(null);
            activity.setVersion(version + 1);
            return new Claim(activity, version + 1, claimToken);
        });
    }

    private ProductDishSnapshotDTO trustedDish(SeckillActivity activity) {
        Result<List<ProductDishSnapshotDTO>> result;
        try {
            result = productClient.listDishes(List.of(activity.getDishId()));
        } catch (RuntimeException ex) {
            throw AttemptFailure.retryable("依赖服务暂时不可用", ex);
        }
        if (result == null || result.getOutcome() == OutcomeStatus.UNKNOWN) {
            throw AttemptFailure.retryable("菜品快照响应未知", null);
        }
        if (result.getCode() != 200) {
            throw classifyReadResult(result, "菜品快照不可用");
        }
        if (result.getData() == null) throw AttemptFailure.retryable("菜品快照响应未知", null);
        return result.getData().stream()
                .filter(item -> item != null && Objects.equals(item.getId(), activity.getDishId()))
                .findFirst()
                .orElseThrow(() -> AttemptFailure.confirmed("菜品快照不可用"));
    }

    private MerchantSummaryDTO trustedMerchant(SeckillActivity activity) {
        Result<MerchantSummaryDTO> single;
        try {
            single = merchantClient.summary(activity.getMerchantId());
        } catch (RuntimeException ex) {
            throw AttemptFailure.retryable("依赖服务暂时不可用", ex);
        }
        if (single != null) {
            if (single.getOutcome() == OutcomeStatus.UNKNOWN) {
                throw AttemptFailure.retryable("商家快照响应未知", null);
            }
            if (single.getCode() != 200) throw classifyReadResult(single, "商家快照不可用");
            if (single.getData() == null) throw AttemptFailure.retryable("商家快照响应未知", null);
            return single.getData();
        }
        // Compatibility with deployments exposing only the existing batch endpoint.
        Result<List<MerchantSummaryDTO>> batch;
        try {
            batch = merchantClient.summaries(List.of(activity.getMerchantId()));
        } catch (RuntimeException ex) {
            throw AttemptFailure.retryable("依赖服务暂时不可用", ex);
        }
        if (batch == null || batch.getOutcome() == OutcomeStatus.UNKNOWN) {
            throw AttemptFailure.retryable("商家快照响应未知", null);
        }
        if (batch.getCode() != 200) {
            throw classifyReadResult(batch, "商家快照不可用");
        }
        if (batch.getData() == null) throw AttemptFailure.retryable("商家快照响应未知", null);
        return batch.getData().stream()
                .filter(item -> item != null && Objects.equals(item.getId(), activity.getMerchantId()))
                .findFirst()
                .orElseThrow(() -> AttemptFailure.confirmed("商家快照不可用"));
    }

    private void validateTrustedSnapshot(SeckillActivity activity,
                                         ProductDishSnapshotDTO dish,
                                         MerchantSummaryDTO merchant) {
        if (!Objects.equals(activity.getDishId(), dish.getId())
                || !Objects.equals(activity.getMerchantId(), dish.getMerchantId())) {
            throw AttemptFailure.confirmed("菜品所属商家已变化");
        }
        if (!Integer.valueOf(1).equals(dish.getStatus())) {
            throw AttemptFailure.confirmed("菜品已下架");
        }
        if (dish.getName() == null || dish.getName().isBlank()
                || dish.getPrice() == null || dish.getPrice().signum() <= 0
                || activity.getSeckillPrice() == null
                || activity.getSeckillPrice().signum() <= 0
                || activity.getSeckillPrice().compareTo(dish.getPrice()) >= 0) {
            throw AttemptFailure.confirmed("菜品销售快照无效");
        }
        if (merchant == null || !Objects.equals(activity.getMerchantId(), merchant.getId())
                || merchant.getShopName() == null || merchant.getShopName().isBlank()) {
            throw AttemptFailure.confirmed("商家快照不可用");
        }
        if (dish.getStock() == null) throw AttemptFailure.confirmed("菜品库存快照不可用");
    }

    private SeckillStockReservationDTO reserve(SeckillStockReserveRequestDTO request) {
        Result<SeckillStockReservationDTO> result;
        try {
            result = productClient.reserveSeckillStock(request);
        } catch (RuntimeException ex) {
            throw AttemptFailure.unknown("库存预占结果未知", ex);
        }
        if (result == null || result.getOutcome() == OutcomeStatus.UNKNOWN) {
            throw AttemptFailure.unknown("库存预占结果未知", null);
        }
        if (result.getCode() != 200) {
            throw classifyMutationResult(result, "库存预占失败");
        }
        if (result.getData() == null) throw AttemptFailure.unknown("库存预占结果未知", null);
        return result.getData();
    }

    private void validateReservationResponse(SeckillStockReserveRequestDTO request,
                                              SeckillStockReservationDTO response,
                                              ProductDishSnapshotDTO dish) {
        if (response == null || response.getId() == null || response.getId() <= 0
                || !Objects.equals(request.getReservationNo(), response.getReservationNo())
                || !Objects.equals(request.getActivityId(), response.getActivityId())
                || !Objects.equals(request.getDishId(), response.getDishId())
                || !Objects.equals(request.getQuantity(), response.getReservedQuantity())
                || !ACTIVE.equals(response.getStatus())
                || response.getUnlimitedStock() == null
                || response.getUnlimitedStock() != (dish.getStock() < 0)) {
            throw AttemptFailure.unknown("商品库存预占响应与请求不一致", null);
        }
        Integer consumed = response.getConsumedQuantity();
        Integer released = response.getReleasedQuantity();
        Integer reserved = response.getReservedQuantity();
        if (reserved == null || reserved < 0 || consumed == null || consumed < 0
                || released == null || released < 0
                || (long) consumed + released > reserved) {
            throw AttemptFailure.unknown("商品库存预占数量不满足不变量", null);
        }
    }

    private boolean claimable(SeckillActivity activity, LocalDateTime now) {
        if (!APPROVED.equals(activity.getStatus())) return false;
        String status = activity.getStockReservationStatus();
        int retryCount = retryCount(activity);
        if (PENDING.equals(status)) {
            return retryCount < properties.stockReservationMaxAttempts()
                    && (activity.getStockReservationNextRetryTime() == null
                    || !activity.getStockReservationNextRetryTime().isAfter(now));
        }
        if (FAILED.equals(status)) {
            return retryCount < properties.stockReservationMaxAttempts()
                    && activity.getStockReservationNextRetryTime() != null
                    && !activity.getStockReservationNextRetryTime().isAfter(now);
        }
        if (PROCESSING.equals(status)) {
            return activity.getStockReservationClaimUntil() == null
                    || !activity.getStockReservationClaimUntil().isAfter(now);
        }
        return false;
    }

    private String preflight(Long requestedActivityId, SeckillActivity activity) {
        Long activityId = activity.getId();
        if (activityId == null || activityId <= 0 || !Objects.equals(activityId, requestedActivityId)
                || activity.getDishId() == null || activity.getDishId() <= 0
                || activity.getMerchantId() == null || activity.getMerchantId() <= 0) {
            throw new BusinessException("批准的活动业务键无效");
        }
        if (activity.getTotalStock() == null || activity.getTotalStock() <= 0
                || activity.getTotalStock() > properties.maxActivityStock()) {
            throw new BusinessException("批准的活动库存数量无效");
        }

        String expected = RESERVATION_NO_PREFIX + activityId;
        if (expected.isBlank() || expected.length() > MAX_RESERVATION_NO_LENGTH) {
            throw new BusinessException("库存预占业务键无效");
        }
        String persisted = activity.getStockReservationNo();
        if (persisted != null && !persisted.isBlank() && !expected.equals(persisted)) {
            throw new BusinessException("库存预占业务键冲突");
        }
        return expected;
    }

    private void markFailed(Claim claim, String message) {
        String error = sanitizeError(new IllegalStateException(message));
        LocalDateTime now = now();
        int retryCount = retryCount(claim.activity());
        LocalDateTime nextRetryTime = retryCount + 1 >= properties.stockReservationMaxAttempts()
                ? null
                : now.plus(retryDelay(retryCount));
        int changed = inTransaction(() -> activityMapper.markStockReservationFailed(
                claim.activity().getId(), claim.version(), claim.claimToken(), error,
                nextRetryTime, now));
        if (changed != 1) {
            log.warn("秒杀库存预占失败回写被 fencing 拒绝 activityId={} claimToken={}",
                    claim.activity().getId(), claim.claimToken());
        }
    }

    private void recordUnknown(Claim claim, String message) {
        String error = sanitizeError(new IllegalStateException(message));
        int changed = inTransaction(() -> activityMapper.recordStockReservationUnknown(
                claim.activity().getId(), claim.version(), claim.claimToken(), error, now()));
        if (changed != 1) {
            log.warn("秒杀库存预占未知结果记录被 fencing 拒绝 activityId={} claimToken={}",
                    claim.activity().getId(), claim.claimToken());
        }
    }

    private void handleAttemptFailure(Claim claim, AttemptFailure failure) {
        if (failure.keepProcessing) {
            recordUnknown(claim, failure.getMessage());
        } else {
            markFailed(claim, failure.getMessage());
        }
    }

    private static <T> AttemptFailure classifyReadResult(Result<T> result, String fallback) {
        int code = result == null ? 503 : result.getCode();
        String message = result == null || result.getMessage() == null || result.getMessage().isBlank()
                ? fallback : result.getMessage();
        if (code == 408 || code == 429 || code >= 500 || result == null
                || result.getOutcome() == OutcomeStatus.UNKNOWN) {
            return AttemptFailure.retryable(message, null);
        }
        return AttemptFailure.confirmed(message);
    }

    private static <T> AttemptFailure classifyMutationResult(Result<T> result, String fallback) {
        int code = result == null ? 503 : result.getCode();
        String message = result == null || result.getMessage() == null || result.getMessage().isBlank()
                ? fallback : result.getMessage();
        if (code == 408 || code == 429 || code >= 500 || result == null
                || result.getOutcome() == OutcomeStatus.UNKNOWN) {
            return AttemptFailure.unknown(message, null);
        }
        return AttemptFailure.confirmed(message);
    }

    private LocalDateTime now() {
        return LocalDateTime.now(clock).withNano(0);
    }

    private Duration retryDelay(int retryCount) {
        long base = properties.stockReservationRetryBase().toMillis();
        long max = properties.stockReservationRetryMax().toMillis();
        long delay = base;
        for (int index = 0; index < retryCount && delay < max; index++) {
            delay = delay > max / 2 ? max : delay * 2;
        }
        return Duration.ofMillis(Math.min(delay, max));
    }

    private static int retryCount(SeckillActivity activity) {
        Integer retryCount = activity.getStockReservationRetryCount();
        return retryCount == null ? 0 : Math.max(0, retryCount);
    }

    private <T> T inTransaction(Supplier<T> action) {
        if (transactionTemplate == null) return action.get();
        return transactionTemplate.execute(status -> action.get());
    }

    private record Claim(SeckillActivity activity, int version, String claimToken) { }

    private static final class AttemptFailure extends RuntimeException {
        private final boolean keepProcessing;
        private final int code;
        private final OutcomeStatus outcome;

        private AttemptFailure(String message, Throwable cause, boolean keepProcessing,
                               int code, OutcomeStatus outcome) {
            super(message, cause);
            this.keepProcessing = keepProcessing;
            this.code = code;
            this.outcome = outcome;
        }

        private static AttemptFailure confirmed(String message) {
            return new AttemptFailure(message, null, false, 400,
                    OutcomeStatus.CONFIRMED_FAILURE);
        }

        private static AttemptFailure retryable(String message, Throwable cause) {
            return new AttemptFailure(message, cause, false, 503,
                    OutcomeStatus.UNKNOWN);
        }

        private static AttemptFailure unknown(String message, Throwable cause) {
            return new AttemptFailure(message, cause, true, 503,
                    OutcomeStatus.UNKNOWN);
        }

        private BusinessException toBusinessException() {
            return new BusinessException(code, getMessage(), outcome);
        }
    }

    static String sanitizeError(Throwable throwable) {
        String value = throwable == null ? "未知错误" : throwable.getMessage();
        if (value == null || value.isBlank()) {
            value = throwable == null ? "未知错误" : throwable.getClass().getSimpleName();
        }
        value = value.replaceAll("[\\p{Cntrl}\\r\\n\\t]+", " ").trim();
        return value.length() <= 500 ? value : value.substring(0, 500);
    }
}
