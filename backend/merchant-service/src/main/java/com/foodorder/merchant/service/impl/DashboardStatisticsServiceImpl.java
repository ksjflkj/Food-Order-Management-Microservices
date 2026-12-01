package com.foodorder.merchant.service.impl;

import com.foodorder.common.client.OwnerMerchantPageSupport;
import com.foodorder.common.exception.BusinessException;
import com.foodorder.common.result.Result;
import com.foodorder.merchant.client.OrderInternalClient;
import com.foodorder.merchant.client.ProductInternalClient;
import com.foodorder.merchant.client.UserInternalClient;
import com.foodorder.merchant.client.dto.OrderAdminStatisticsDTO;
import com.foodorder.merchant.client.dto.OrderMerchantStatisticsDTO;
import com.foodorder.merchant.mapper.MerchantMapper;
import com.foodorder.merchant.service.DashboardStatisticsService;
import com.foodorder.merchant.vo.AdminDashboardVO;
import com.foodorder.merchant.vo.MerchantStatisticsVO;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.Future;
import java.util.concurrent.FutureTask;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

@Service
public class DashboardStatisticsServiceImpl implements DashboardStatisticsService {
    private static final int STATUS_ACTIVE = 1;
    private static final DateTimeFormatter DAY_LABEL_FORMATTER = DateTimeFormatter.ofPattern("MM-dd");
    private static final String REMOTE_BUSY_MESSAGE = "平台统计服务繁忙，请稍后重试";
    private static final Duration DEFAULT_REMOTE_FANOUT_DEADLINE = Duration.ofSeconds(4);

    private final MerchantMapper merchantMapper;
    private final UserInternalClient userInternalClient;
    private final ProductInternalClient productInternalClient;
    private final OrderInternalClient orderInternalClient;
    private final Executor remoteExecutor;
    private final long remoteFanoutDeadlineNanos;
    private final LongSupplier nanoTime;

    public DashboardStatisticsServiceImpl(
            MerchantMapper merchantMapper,
            UserInternalClient userInternalClient,
            ProductInternalClient productInternalClient,
            OrderInternalClient orderInternalClient
    ) {
        this(merchantMapper, userInternalClient, productInternalClient, orderInternalClient,
                Runnable::run, DEFAULT_REMOTE_FANOUT_DEADLINE);
    }

    public DashboardStatisticsServiceImpl(
            MerchantMapper merchantMapper,
            UserInternalClient userInternalClient,
            ProductInternalClient productInternalClient,
            OrderInternalClient orderInternalClient,
            @Qualifier("dashboardRemoteFanoutExecutor") Executor remoteExecutor
    ) {
        this(merchantMapper, userInternalClient, productInternalClient, orderInternalClient,
                remoteExecutor, DEFAULT_REMOTE_FANOUT_DEADLINE);
    }

    @Autowired
    public DashboardStatisticsServiceImpl(
            MerchantMapper merchantMapper,
            UserInternalClient userInternalClient,
            ProductInternalClient productInternalClient,
            OrderInternalClient orderInternalClient,
            @Qualifier("dashboardRemoteFanoutExecutor") Executor remoteExecutor,
            @Value("${foodorder.dashboard-remote.deadline:4s}") Duration remoteFanoutDeadline
    ) {
        this(merchantMapper, userInternalClient, productInternalClient, orderInternalClient,
                remoteExecutor, remoteFanoutDeadline, System::nanoTime);
    }

    DashboardStatisticsServiceImpl(
            MerchantMapper merchantMapper,
            UserInternalClient userInternalClient,
            ProductInternalClient productInternalClient,
            OrderInternalClient orderInternalClient,
            Executor remoteExecutor,
            Duration remoteFanoutDeadline,
            LongSupplier nanoTime
    ) {
        this.merchantMapper = merchantMapper;
        this.userInternalClient = userInternalClient;
        this.productInternalClient = productInternalClient;
        this.orderInternalClient = orderInternalClient;
        this.remoteExecutor = remoteExecutor;
        this.remoteFanoutDeadlineNanos = requirePositiveDeadline(remoteFanoutDeadline);
        this.nanoTime = nanoTime;
    }

    @Override
    public AdminDashboardVO getAdminDashboard() {
        long deadlineNanos = nanoTime.getAsLong() + remoteFanoutDeadlineNanos;
        List<FutureTask<?>> submittedTasks = new ArrayList<>(3);
        BlockingQueue<FutureTask<?>> completedTasks = new LinkedBlockingQueue<>();
        try {
            FutureTask<OrderAdminStatisticsDTO> orderStatsFuture = submitRemote(() ->
                    unwrap(orderInternalClient.adminStatistics(), new OrderAdminStatisticsDTO()),
                    submittedTasks, completedTasks
            );
            FutureTask<Long> userCountFuture = submitRemote(
                    () -> unwrap(userInternalClient.count(), 0L), submittedTasks, completedTasks
            );
            FutureTask<Long> dishCountFuture = submitRemote(
                    () -> unwrap(productInternalClient.dishCount(), 0L), submittedTasks, completedTasks
            );
            Long merchantCount = merchantMapper.selectDashboardMerchantCount();
            Long activeMerchantCount = merchantMapper.selectDashboardMerchantCountByStatus(STATUS_ACTIVE);
            awaitAll(submittedTasks.size(), completedTasks, deadlineNanos);
            OrderAdminStatisticsDTO orderStats = completedValue(orderStatsFuture);

            AdminDashboardVO vo = new AdminDashboardVO();
            vo.setUserCount(completedValue(userCountFuture));
            vo.setMerchantCount(merchantCount);
            vo.setActiveMerchantCount(activeMerchantCount);
            vo.setDishCount(completedValue(dishCountFuture));
            vo.setOrderCount(nullToZero(orderStats.getOrderCount()));
            vo.setPaidOrderCount(nullToZero(orderStats.getPaidOrderCount()));
            vo.setTotalSalesAmount(nullToZero(orderStats.getTotalSalesAmount()));
            vo.setRefundAmount(nullToZero(orderStats.getRefundAmount()));
            vo.setNetSalesAmount(nullToZero(orderStats.getNetSalesAmount()));
            vo.setTodayOrderCount(nullToZero(orderStats.getTodayOrderCount()));
            vo.setTodayPaidOrderCount(nullToZero(orderStats.getTodayPaidOrderCount()));
            vo.setTodaySalesAmount(nullToZero(orderStats.getTodaySalesAmount()));
            vo.setTodayRefundAmount(nullToZero(orderStats.getTodayRefundAmount()));
            vo.setOrderConversionRate(nullToZero(orderStats.getOrderConversionRate()));
            vo.setRefundRate(nullToZero(orderStats.getRefundRate()));
            vo.setDailySales(mapAdminDailySales(orderStats.getDailySales()));
            return vo;
        } finally {
            cancelUnfinished(submittedTasks);
        }
    }

    @Override
    public MerchantStatisticsVO getMerchantStatistics(Long userId) {
        long deadlineNanos = nanoTime.getAsLong() + remoteFanoutDeadlineNanos;
        Result<List<Long>> merchantIdsResult;
        try {
            merchantIdsResult = OwnerMerchantPageSupport.collectUntil(
                    (afterId, limit) -> Result.success(
                            merchantMapper.selectActiveIdsByOwnerPage(userId, afterId, limit)
                    ),
                    nanoTime,
                    deadlineNanos
            );
        } catch (RuntimeException failure) {
            throw new BusinessException(503, "店铺服务暂时不可用，请稍后重试");
        }
        if (merchantIdsResult == null || merchantIdsResult.getCode() != 200) {
            throw BusinessException.fromResult(merchantIdsResult, "店铺分页收集失败");
        }
        List<Long> merchantIds = merchantIdsResult.getData();
        if (merchantIds.isEmpty()) {
            return emptyMerchantStatistics();
        }

        OrderMerchantStatisticsDTO orderStats = invokeRemoteUntil(
                () -> loadMerchantOrderStatistics(merchantIds),
                deadlineNanos
        );
        return mapMerchantStatistics(orderStats);
    }

    private OrderMerchantStatisticsDTO loadMerchantOrderStatistics(List<Long> merchantIds) {
        try {
            return unwrapRequired(
                    orderInternalClient.merchantStatistics(merchantIds),
                    new OrderMerchantStatisticsDTO()
            );
        } catch (BusinessException failure) {
            throw failure;
        } catch (RuntimeException failure) {
            throw new BusinessException(503, REMOTE_BUSY_MESSAGE);
        }
    }

    private MerchantStatisticsVO mapMerchantStatistics(OrderMerchantStatisticsDTO orderStats) {
        MerchantStatisticsVO vo = new MerchantStatisticsVO();
        vo.setOrderCount(nullToZero(orderStats.getOrderCount()));
        vo.setPaidOrderCount(nullToZero(orderStats.getPaidOrderCount()));
        vo.setTotalSalesAmount(nullToZero(orderStats.getTotalSalesAmount()));
        vo.setRefundAmount(nullToZero(orderStats.getRefundAmount()));
        vo.setNetSalesAmount(nullToZero(orderStats.getNetSalesAmount()));
        vo.setTodayOrderCount(nullToZero(orderStats.getTodayOrderCount()));
        vo.setTodayPaidOrderCount(nullToZero(orderStats.getTodayPaidOrderCount()));
        vo.setTodaySalesAmount(nullToZero(orderStats.getTodaySalesAmount()));
        vo.setTodayRefundAmount(nullToZero(orderStats.getTodayRefundAmount()));
        vo.setAverageOrderAmount(nullToZero(orderStats.getAverageOrderAmount()));
        vo.setOrderConversionRate(nullToZero(orderStats.getOrderConversionRate()));
        vo.setRefundRate(nullToZero(orderStats.getRefundRate()));
        vo.setDailySales(mapMerchantDailySales(orderStats.getDailySales()));
        vo.setHotDishes(mapHotDishes(orderStats.getHotDishes()));
        return vo;
    }

    private MerchantStatisticsVO emptyMerchantStatistics() {
        MerchantStatisticsVO vo = new MerchantStatisticsVO();
        vo.setDailySales(emptyMerchantDailySales());
        return vo;
    }

    private List<AdminDashboardVO.DailySalesVO> mapAdminDailySales(List<OrderMerchantStatisticsDTO.DailySalesDTO> dailySales) {
        if (dailySales == null || dailySales.isEmpty()) {
            return emptyAdminDailySales();
        }
        return dailySales.stream().map(this::mapAdminDailySales).toList();
    }

    private AdminDashboardVO.DailySalesVO mapAdminDailySales(OrderMerchantStatisticsDTO.DailySalesDTO source) {
        AdminDashboardVO.DailySalesVO target = new AdminDashboardVO.DailySalesVO();
        target.setDate(source.getDate());
        target.setTotalAmount(nullToZero(source.getTotalAmount()));
        target.setOrderCount(nullToZero(source.getOrderCount()));
        return target;
    }

    private List<MerchantStatisticsVO.DailySalesVO> mapMerchantDailySales(List<OrderMerchantStatisticsDTO.DailySalesDTO> dailySales) {
        if (dailySales == null || dailySales.isEmpty()) {
            return emptyMerchantDailySales();
        }
        return dailySales.stream().map(this::mapMerchantDailySales).toList();
    }

    private MerchantStatisticsVO.DailySalesVO mapMerchantDailySales(OrderMerchantStatisticsDTO.DailySalesDTO source) {
        MerchantStatisticsVO.DailySalesVO target = new MerchantStatisticsVO.DailySalesVO();
        target.setDate(source.getDate());
        target.setTotalAmount(nullToZero(source.getTotalAmount()));
        target.setOrderCount(nullToZero(source.getOrderCount()));
        return target;
    }

    private List<MerchantStatisticsVO.HotDishVO> mapHotDishes(List<OrderMerchantStatisticsDTO.HotDishDTO> hotDishes) {
        if (hotDishes == null || hotDishes.isEmpty()) {
            return List.of();
        }
        return hotDishes.stream().map(source -> {
            MerchantStatisticsVO.HotDishVO target = new MerchantStatisticsVO.HotDishVO();
            target.setDishId(source.getDishId());
            target.setDishName(source.getDishName());
            target.setSalesCount(nullToZero(source.getSalesCount()));
            return target;
        }).toList();
    }

    private List<AdminDashboardVO.DailySalesVO> emptyAdminDailySales() {
        return emptyDailySales(this::newAdminDailySales);
    }

    private List<MerchantStatisticsVO.DailySalesVO> emptyMerchantDailySales() {
        return emptyDailySales(this::newMerchantDailySales);
    }

    private <T> List<T> emptyDailySales(Function<String, T> factory) {
        LocalDate today = LocalDate.now();
        List<T> dailySales = new ArrayList<>();
        for (int i = 6; i >= 0; i--) {
            dailySales.add(factory.apply(today.minusDays(i).format(DAY_LABEL_FORMATTER)));
        }
        return dailySales;
    }

    private AdminDashboardVO.DailySalesVO newAdminDailySales(String date) {
        AdminDashboardVO.DailySalesVO daily = new AdminDashboardVO.DailySalesVO();
        daily.setDate(date);
        return daily;
    }

    private MerchantStatisticsVO.DailySalesVO newMerchantDailySales(String date) {
        MerchantStatisticsVO.DailySalesVO daily = new MerchantStatisticsVO.DailySalesVO();
        daily.setDate(date);
        return daily;
    }

    private <T> T unwrap(Result<T> result, T fallback) {
        if (result == null || result.getData() == null) {
            return fallback;
        }
        return result.getData();
    }

    private <T> T unwrapRequired(Result<T> result, T fallback) {
        if (result == null || result.getCode() != 200) {
            throw BusinessException.fromResult(result, REMOTE_BUSY_MESSAGE);
        }
        return result.getData() == null ? fallback : result.getData();
    }

    private Long nullToZero(Long value) {
        return value == null ? 0L : value;
    }

    private Integer nullToZero(Integer value) {
        return value == null ? 0 : value;
    }

    private BigDecimal nullToZero(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }

    private <T> FutureTask<T> submitRemote(
            Supplier<T> invocation,
            List<FutureTask<?>> submittedTasks,
            BlockingQueue<FutureTask<?>> completedTasks
    ) {
        FutureTask<T> task = new FutureTask<>(invocation::get) {
            @Override
            protected void done() {
                completedTasks.add(this);
            }
        };
        submittedTasks.add(task);
        try {
            remoteExecutor.execute(task);
            return task;
        } catch (RejectedExecutionException rejected) {
            throw new BusinessException(503, REMOTE_BUSY_MESSAGE);
        }
    }

    private <T> T invokeRemoteUntil(Supplier<T> invocation, long deadlineNanos) {
        List<FutureTask<?>> submittedTasks = new ArrayList<>(1);
        BlockingQueue<FutureTask<?>> completedTasks = new LinkedBlockingQueue<>();
        try {
            FutureTask<T> task = submitRemote(invocation, submittedTasks, completedTasks);
            awaitAll(1, completedTasks, deadlineNanos);
            return completedValue(task);
        } finally {
            cancelUnfinished(submittedTasks);
        }
    }

    private void awaitAll(
            int expectedTaskCount,
            BlockingQueue<FutureTask<?>> completedTasks,
            long deadlineNanos
    ) {
        for (int completedCount = 0; completedCount < expectedTaskCount; completedCount++) {
            long remainingNanos = deadlineNanos - nanoTime.getAsLong();
            if (remainingNanos <= 0) {
                throw remoteUnavailable();
            }
            FutureTask<?> completed;
            try {
                completed = completedTasks.poll(remainingNanos, TimeUnit.NANOSECONDS);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw remoteUnavailable();
            }
            if (completed == null) {
                throw remoteUnavailable();
            }
            if (deadlineNanos - nanoTime.getAsLong() <= 0) {
                throw remoteUnavailable();
            }
            completedValue(completed);
        }
    }

    private <T> T completedValue(Future<T> future) {
        try {
            return future.get();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw remoteUnavailable();
        } catch (ExecutionException failed) {
            throw propagate(failed.getCause());
        } catch (CancellationException cancelled) {
            throw remoteUnavailable();
        }
    }

    private RuntimeException propagate(Throwable cause) {
        if (cause instanceof RuntimeException runtime) {
            return runtime;
        }
        if (cause instanceof Error error) {
            throw error;
        }
        return remoteUnavailable();
    }

    private void cancelUnfinished(List<? extends Future<?>> futures) {
        futures.stream()
                .filter(future -> !future.isDone())
                .forEach(future -> future.cancel(true));
    }

    private BusinessException remoteUnavailable() {
        return new BusinessException(503, REMOTE_BUSY_MESSAGE);
    }

    private static long requirePositiveDeadline(Duration deadline) {
        if (deadline == null || deadline.isZero() || deadline.isNegative()) {
            throw new IllegalArgumentException("remoteFanoutDeadline must be positive");
        }
        return deadline.toNanos();
    }
}
