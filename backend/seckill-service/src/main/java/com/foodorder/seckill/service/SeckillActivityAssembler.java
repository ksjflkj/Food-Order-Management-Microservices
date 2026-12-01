package com.foodorder.seckill.service;

import com.foodorder.common.exception.BusinessException;
import com.foodorder.common.result.Result;
import com.foodorder.seckill.client.MerchantInternalClient;
import com.foodorder.seckill.client.ProductInternalClient;
import com.foodorder.seckill.client.dto.MerchantSummaryDTO;
import com.foodorder.seckill.client.dto.ProductDishSnapshotDTO;
import com.foodorder.seckill.config.SeckillProperties;
import com.foodorder.seckill.constant.SeckillWarmupStatus;
import com.foodorder.seckill.entity.SeckillActivity;
import com.foodorder.seckill.mapper.SeckillOrderMapper;
import com.foodorder.seckill.vo.SeckillActivityAuditVO;
import com.foodorder.seckill.vo.SeckillActivityVO;
import feign.FeignException;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.convert.DurationStyle;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.FutureTask;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;
import java.util.stream.Collectors;

@Component
public class SeckillActivityAssembler {
    private final ProductInternalClient productClient;
    private final MerchantInternalClient merchantClient;
    private final SeckillProperties properties;
    private final Clock clock;
    private final Executor remoteFanoutExecutor;
    private final long remoteFanoutDeadlineNanos;
    /** 运营态富化来源，可为 null（见最宽构造器的说明）。 */
    private final SeckillStockService stockService;
    /** 物化统计富化来源，可为 null（见最宽构造器的说明）。 */
    private final SeckillOrderMapper orderMapper;

    @Autowired
    public SeckillActivityAssembler(ProductInternalClient productClient, MerchantInternalClient merchantClient,
                                    SeckillProperties properties, Clock clock,
                                    @Qualifier("seckillActivityRemoteFanoutExecutor") Executor remoteFanoutExecutor,
                                    @Value("${foodorder.seckill.activity-remote-deadline:4s}") String remoteFanoutDeadline,
                                    ObjectProvider<SeckillStockService> stockServiceProvider,
                                    ObjectProvider<SeckillOrderMapper> orderMapperProvider) {
        this(productClient, merchantClient, properties, clock, remoteFanoutExecutor,
                parseDuration(remoteFanoutDeadline),
                stockServiceProvider.getIfAvailable(), orderMapperProvider.getIfAvailable());
    }

    /**
     * 最宽构造器。{@code stockService} 与 {@code orderMapper} 允许为 null：它们只提供**富化**字段
     * （运营态数据、物化统计），缺失时对应字段留空，装配主体照常返回 —— 这是既有的、有测试覆盖的
     * 降级语义，不是护栏缺失。生产上两者都是容器里的 bean（{@code @Service} 与 {@code @MapperScan}），
     * 必然注入。
     *
     * <p>原先这两个依赖走 {@code @Autowired(required = false)} 的 setter 注入，违反仓库的构造器注入
     * 约定，也让对象在构造完成后仍处于半初始化状态。
     */
    SeckillActivityAssembler(ProductInternalClient productClient, MerchantInternalClient merchantClient,
                             SeckillProperties properties, Clock clock,
                             Executor remoteFanoutExecutor, Duration remoteFanoutDeadline,
                             SeckillStockService stockService, SeckillOrderMapper orderMapper) {
        this.productClient = productClient;
        this.merchantClient = merchantClient;
        this.properties = properties;
        this.clock = clock;
        this.remoteFanoutExecutor = Objects.requireNonNull(remoteFanoutExecutor, "remoteFanoutExecutor");
        this.remoteFanoutDeadlineNanos = requirePositiveDeadline(remoteFanoutDeadline);
        this.stockService = stockService;
        this.orderMapper = orderMapper;
    }

    SeckillActivityAssembler(ProductInternalClient productClient, MerchantInternalClient merchantClient,
                             SeckillProperties properties, Clock clock,
                             Executor remoteFanoutExecutor, Duration remoteFanoutDeadline) {
        this(productClient, merchantClient, properties, clock, remoteFanoutExecutor, remoteFanoutDeadline,
                null, null);
    }

    SeckillActivityAssembler(ProductInternalClient productClient, MerchantInternalClient merchantClient,
                             SeckillProperties properties, Clock clock) {
        this(productClient, merchantClient, properties, clock, Runnable::run, Duration.ofSeconds(4));
    }

    /** discountRate is the seckill/original ratio, rounded to four decimal places. */
    public List<SeckillActivityVO> assemble(List<SeckillActivity> activities,
                                            Map<Long, List<SeckillActivityAuditVO>> audits) {
        if (activities == null || activities.isEmpty()) return List.of();
        List<Long> activityIds = distinct(activities.stream().map(SeckillActivity::getId).toList());
        List<Long> dishIds = distinct(activities.stream()
                .filter(activity -> !hasFrozenDish(activity))
                .map(SeckillActivity::getDishId).toList());
        List<Long> merchantIds = distinct(activities.stream()
                .filter(activity -> !hasFrozenMerchant(activity))
                .map(SeckillActivity::getMerchantId).toList());
        RemoteSnapshots remoteSnapshots = loadRemoteSnapshots(dishIds, merchantIds);
        Map<Long, ProductDishSnapshotDTO> dishes = remoteSnapshots.dishes();
        Map<Long, MerchantSummaryDTO> merchants = remoteSnapshots.merchants();
        if (!dishes.keySet().containsAll(dishIds) || !merchants.keySet().containsAll(merchantIds)) {
            throw unavailable();
        }
        List<SeckillActivity> stats = orderMapper == null || activityIds.isEmpty()
                ? List.of() : orderMapper.selectMaterializationStats(activityIds);
        Map<Long, SeckillActivity> materializationStats = stats == null ? Map.of() : stats.stream()
                .filter(item -> item != null && item.getId() != null)
                .collect(Collectors.toMap(SeckillActivity::getId, item -> item, (a, b) -> a));
        Map<Long, SeckillStockService.OperationalData> operationalData = Map.of();
        boolean redisUnavailable = false;
        if (stockService != null) {
            try {
                operationalData = stockService.currentOperationalData(
                        activities.stream().map(SeckillActivity::getId).toList());
            } catch (RuntimeException ex) {
                redisUnavailable = true;
            }
        }
        Map<Long, SeckillStockService.OperationalData> finalOperationalData = operationalData;
        boolean finalRedisUnavailable = redisUnavailable;
        return activities.stream().map(activity -> toVO(activity, dishes.get(activity.getDishId()),
                merchants.get(activity.getMerchantId()), audits.getOrDefault(activity.getId(), List.of()),
                materializationStats.get(activity.getId()),
                finalOperationalData.get(activity.getId()), finalRedisUnavailable)).toList();
    }

    private SeckillActivityVO toVO(SeckillActivity a, ProductDishSnapshotDTO dish, MerchantSummaryDTO merchant,
                                   List<SeckillActivityAuditVO> audits,
                                   SeckillActivity materializationStats,
                                   SeckillStockService.OperationalData operationalData, boolean redisUnavailable) {
        SeckillActivityVO vo = new SeckillActivityVO();
        vo.setId(a.getId()); vo.setMerchantId(a.getMerchantId());
        boolean frozenMerchant = hasFrozenMerchant(a);
        boolean frozenDish = hasFrozenDish(a);
        vo.setMerchantName(frozenMerchant ? a.getMerchantNameSnapshot() : merchant.getShopName());
        vo.setDishId(a.getDishId());
        vo.setDishName(frozenDish ? a.getDishNameSnapshot() : dish.getName());
        vo.setDishImage(frozenDish ? a.getDishImageSnapshot() : dish.getImage());
        BigDecimal originalPrice = frozenDish ? a.getOriginalPriceSnapshot() : dish.getPrice();
        vo.setOriginalPrice(originalPrice); vo.setSeckillPrice(a.getSeckillPrice()); vo.setTitle(a.getTitle());
        vo.setTotalStock(a.getTotalStock()); vo.setAvailableStock(a.getAvailableStock()); vo.setPerUserLimit(a.getPerUserLimit());
        vo.setStartTime(a.getStartTime()); vo.setEndTime(a.getEndTime()); vo.setStatus(a.getStatus());
        vo.setSubmitTime(a.getSubmitTime()); vo.setReviewerId(a.getReviewerId()); vo.setReviewTime(a.getReviewTime());
        vo.setWarmedUp(a.getWarmedUp()); vo.setCreateTime(a.getCreateTime()); vo.setUpdateTime(a.getUpdateTime());
        vo.setWarmupStatus(a.getWarmupStatus()); vo.setWarmupRetryCount(a.getWarmupRetryCount());
        vo.setWarmupError(a.getWarmupError()); vo.setReviewReason(a.getReviewReason()); vo.setVersion(a.getVersion());
        vo.setStockReservationStatus(a.getStockReservationStatus());
        vo.setStockReservationRetryCount(a.getStockReservationRetryCount());
        vo.setStockReservationError(sanitizeError(a.getStockReservationError()));
        vo.setPendingMaterializationCount(materializationStats == null
                || materializationStats.getPendingMaterializationCount() == null
                ? 0L : materializationStats.getPendingMaterializationCount());
        vo.setFailedMaterializationCount(materializationStats == null
                || materializationStats.getFailedMaterializationCount() == null
                ? 0L : materializationStats.getFailedMaterializationCount());
        vo.setLatestMaterializationError(materializationStats == null
                ? null : sanitizeError(materializationStats.getLatestMaterializationError()));
        vo.setAudits(audits == null ? List.of() : audits);
        if (operationalData != null) {
            if (operationalData.availableStock() != null) {
                vo.setAvailableStock(Math.toIntExact(operationalData.availableStock()));
            }
            vo.setSuccessCount(operationalData.successCount());
            vo.setFailedCount(operationalData.failedCount());
        }
        List<String> warnings = new ArrayList<>();
        if (dish != null && !Integer.valueOf(1).equals(dish.getStatus())) warnings.add("菜品已下架");
        if (originalPrice == null || a.getSeckillPrice() == null || a.getSeckillPrice().signum() <= 0
                || a.getSeckillPrice().compareTo(originalPrice) >= 0) {
            warnings.add("秒杀价格无效");
        } else {
            vo.setDiscountRate(a.getSeckillPrice().divide(originalPrice, 4, RoundingMode.HALF_UP));
            if (vo.getDiscountRate().compareTo(new java.math.BigDecimal("0.5")) <= 0) warnings.add("折扣低于或等于五折");
        }
        if (a.getTotalStock() != null && a.getTotalStock() >= properties.maxActivityStock()) warnings.add("库存达到配置上限");
        LocalDateTime leadBoundary = LocalDateTime.now(clock).plus(properties.minReviewLeadTime());
        if (a.getStartTime() != null && a.getStartTime().isBefore(leadBoundary)) warnings.add("活动开始时间进入审核提前期");
        if (SeckillWarmupStatus.FAILED.equals(a.getWarmupStatus())) warnings.add("库存预热失败");
        if (SeckillWarmupStatus.MANUAL_REQUIRED.equals(a.getWarmupStatus())) warnings.add("库存预热重试已耗尽，需人工处理");
        if (SeckillWarmupStatus.FAILED.equals(a.getStockReservationStatus())) warnings.add("商品库存预占失败");
        if (redisUnavailable) warnings.add("Redis运行数据暂不可用");
        vo.setRiskWarnings(warnings);
        return vo;
    }

    private static List<Long> distinct(Collection<Long> ids) {
        LinkedHashSet<Long> distinct = ids.stream().filter(java.util.Objects::nonNull)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        return List.copyOf(distinct);
    }

    private static boolean hasFrozenMerchant(SeckillActivity activity) {
        return activity.getMerchantNameSnapshot() != null
                && !activity.getMerchantNameSnapshot().isBlank();
    }

    private static boolean hasFrozenDish(SeckillActivity activity) {
        return activity.getDishNameSnapshot() != null
                && !activity.getDishNameSnapshot().isBlank()
                && activity.getOriginalPriceSnapshot() != null;
    }

    private static String sanitizeError(String value) {
        if (value == null) return null;
        String sanitized = value.replaceAll("[\\p{Cntrl}\\r\\n\\t]+", " ").trim();
        return sanitized.length() <= 500 ? sanitized : sanitized.substring(0, 500);
    }

    private <T> List<T> data(Supplier<Result<List<T>>> call) {
        Result<List<T>> result;
        try { result = call.get(); } catch (FeignException exception) { throw unavailable(); }
        if (result == null || result.getCode() != 200 || result.getData() == null) throw unavailable();
        return result.getData();
    }

    private RemoteSnapshots loadRemoteSnapshots(List<Long> dishIds, List<Long> merchantIds) {
        long deadlineNanos = System.nanoTime() + remoteFanoutDeadlineNanos;
        List<FutureTask<?>> submittedTasks = new ArrayList<>(2);
        BlockingQueue<FutureTask<?>> completedTasks = new LinkedBlockingQueue<>();
        FutureTask<List<ProductDishSnapshotDTO>> dishesFuture = null;
        FutureTask<List<MerchantSummaryDTO>> merchantsFuture = null;
        try {
            if (!dishIds.isEmpty()) {
                dishesFuture = submitRemote(() -> data(() -> productClient.listDishes(dishIds)),
                        submittedTasks, completedTasks, deadlineNanos);
            }
            if (!merchantIds.isEmpty()) {
                merchantsFuture = submitRemote(() -> data(() -> merchantClient.summaries(merchantIds)),
                        submittedTasks, completedTasks, deadlineNanos);
            }
            awaitAll(submittedTasks.size(), completedTasks, deadlineNanos);
            List<ProductDishSnapshotDTO> dishSnapshots = dishesFuture == null ? List.of() : dishesFuture.get();
            List<MerchantSummaryDTO> merchantSnapshots = merchantsFuture == null ? List.of() : merchantsFuture.get();
            return new RemoteSnapshots(
                    dishSnapshots.stream()
                            .filter(item -> item != null && item.getId() != null)
                            .collect(Collectors.toMap(ProductDishSnapshotDTO::getId, item -> item, (a, b) -> a)),
                    merchantSnapshots.stream()
                            .filter(item -> item != null && item.getId() != null)
                            .collect(Collectors.toMap(MerchantSummaryDTO::getId, item -> item, (a, b) -> a)));
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw unavailable();
        } catch (ExecutionException | TimeoutException | RuntimeException exception) {
            throw unavailable();
        } finally {
            submittedTasks.stream().filter(task -> !task.isDone()).forEach(task -> task.cancel(true));
        }
    }

    private <T> FutureTask<T> submitRemote(Supplier<T> invocation,
                                           List<FutureTask<?>> submittedTasks,
                                           BlockingQueue<FutureTask<?>> completedTasks,
                                           long deadlineNanos) throws TimeoutException {
        requireTimeRemaining(deadlineNanos);
        FutureTask<T> task = new FutureTask<>(invocation::get) {
            @Override
            protected void done() {
                completedTasks.add(this);
            }
        };
        submittedTasks.add(task);
        try {
            remoteFanoutExecutor.execute(task);
        } catch (RuntimeException rejected) {
            submittedTasks.remove(task);
            throw rejected;
        }
        requireTimeRemaining(deadlineNanos);
        return task;
    }

    private static void awaitAll(int expectedCompletions,
                                 BlockingQueue<FutureTask<?>> completedTasks,
                                 long deadlineNanos)
            throws InterruptedException, ExecutionException, TimeoutException {
        for (int completedCount = 0; completedCount < expectedCompletions; completedCount++) {
            long remainingNanos = deadlineNanos - System.nanoTime();
            if (remainingNanos <= 0) throw new TimeoutException("seckill activity remote deadline exceeded");
            FutureTask<?> completed = completedTasks.poll(remainingNanos, TimeUnit.NANOSECONDS);
            if (completed == null || deadlineNanos - System.nanoTime() <= 0) {
                throw new TimeoutException("seckill activity remote deadline exceeded");
            }
            completed.get();
        }
    }

    private static void requireTimeRemaining(long deadlineNanos) throws TimeoutException {
        if (deadlineNanos - System.nanoTime() <= 0) {
            throw new TimeoutException("seckill activity remote deadline exceeded");
        }
    }

    private static long requirePositiveDeadline(Duration deadline) {
        if (deadline == null || deadline.isZero() || deadline.isNegative()) {
            throw new IllegalArgumentException("seckill activity remote deadline must be positive");
        }
        return deadline.toNanos();
    }

    private static Duration parseDuration(String value) {
        try {
            return DurationStyle.detectAndParse(value);
        } catch (RuntimeException failure) {
            throw new IllegalArgumentException("seckill activity remote deadline must be a duration, but was " + value,
                    failure);
        }
    }

    private record RemoteSnapshots(Map<Long, ProductDishSnapshotDTO> dishes,
                                   Map<Long, MerchantSummaryDTO> merchants) {
    }

    private static BusinessException unavailable() { return new BusinessException(503, "依赖服务暂时不可用"); }
}
