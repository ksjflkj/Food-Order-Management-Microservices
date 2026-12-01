package com.foodorder.order.config;

import com.foodorder.common.trace.TraceIdTaskDecorator;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

import java.util.concurrent.ThreadPoolExecutor;

@Configuration(proxyBeanMethods = false)
public class OrderSchedulingConfig {
    public static final String LIFECYCLE_TASK_SCHEDULER = "orderLifecycleTaskScheduler";
    public static final String EVENT_DISPATCH_EXECUTOR = "orderEventDispatchExecutor";
    public static final String EVENT_WORKER_EXECUTOR = "orderEventWorkerExecutor";
    public static final String AFTER_SALE_TASK_SCHEDULER = "afterSaleTaskScheduler";
    public static final String FULFILLMENT_NOTICE_SCHEDULER = "fulfillmentNoticeScheduler";

    // 履约通知渠道阻塞不能占用售后退款/资源恢复线程。
    @Bean(name = FULFILLMENT_NOTICE_SCHEDULER)
    ThreadPoolTaskScheduler fulfillmentNoticeScheduler() {
        ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
        scheduler.setPoolSize(1);
        scheduler.setThreadNamePrefix("fulfillment-notice-");
        scheduler.setRemoveOnCancelPolicy(true);
        scheduler.setContinueExistingPeriodicTasksAfterShutdownPolicy(false);
        scheduler.setExecuteExistingDelayedTasksAfterShutdownPolicy(false);
        scheduler.setWaitForTasksToCompleteOnShutdown(true);
        scheduler.setAwaitTerminationSeconds(10);
        return scheduler;
    }

    // 售后远程补偿使用独立线程，避免下游超时占用履约计时器。
    @Bean(name = AFTER_SALE_TASK_SCHEDULER)
    ThreadPoolTaskScheduler afterSaleTaskScheduler() {
        ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
        scheduler.setPoolSize(1);
        scheduler.setThreadNamePrefix("after-sale-recovery-");
        scheduler.setRemoveOnCancelPolicy(true);
        scheduler.setContinueExistingPeriodicTasksAfterShutdownPolicy(false);
        scheduler.setExecuteExistingDelayedTasksAfterShutdownPolicy(false);
        scheduler.setWaitForTasksToCompleteOnShutdown(true);
        scheduler.setAwaitTerminationSeconds(10);
        return scheduler;
    }

    @Bean(name = LIFECYCLE_TASK_SCHEDULER)
    ThreadPoolTaskScheduler orderLifecycleTaskScheduler() {
        ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
        scheduler.setPoolSize(2);
        scheduler.setThreadNamePrefix("order-lifecycle-schedule-");
        scheduler.setRemoveOnCancelPolicy(true);
        scheduler.setContinueExistingPeriodicTasksAfterShutdownPolicy(false);
        scheduler.setExecuteExistingDelayedTasksAfterShutdownPolicy(false);
        scheduler.setWaitForTasksToCompleteOnShutdown(true);
        scheduler.setAwaitTerminationSeconds(10);
        return scheduler;
    }

    @Bean(name = EVENT_DISPATCH_EXECUTOR)
    ThreadPoolTaskExecutor orderEventDispatchExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(1);
        executor.setMaxPoolSize(1);
        executor.setQueueCapacity(1);
        executor.setThreadNamePrefix("order-event-dispatch-");
        executor.setTaskDecorator(new TraceIdTaskDecorator());
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.AbortPolicy());
        executor.setStrictEarlyShutdown(true);
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(10);
        return executor;
    }

    @Bean(name = EVENT_WORKER_EXECUTOR)
    ThreadPoolTaskExecutor orderEventWorkerExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(4);
        executor.setMaxPoolSize(4);
        executor.setQueueCapacity(50);
        executor.setThreadNamePrefix("order-event-worker-");
        executor.setTaskDecorator(new TraceIdTaskDecorator());
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.AbortPolicy());
        executor.setStrictEarlyShutdown(true);
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(10);
        return executor;
    }
}
