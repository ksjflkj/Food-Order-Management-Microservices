package com.foodorder.order.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.LocalDateTime;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;

import static com.foodorder.order.config.OrderSchedulingConfig.EVENT_DISPATCH_EXECUTOR;

/**
 * 订单事件写入 outbox 后，在事务提交后立即异步触发一次派发，避免干等定时任务的下一次轮询
 * （原先最多 60 秒延迟，导致「接单」通知与「完成」通知被同一次调度一起发出）。
 *
 * <p>关键约束：必须在 afterCommit 触发。事务未提交前 outbox 记录对新事务不可见，提前派发会扫不到。
 * 定时任务 {@code OrderEventDispatchTask} 保留为短周期兜底，负责补发本次触发失败或漏掉的事件，
 * 因此这里的异步派发失败只记日志、不抛出。若即时扫描扫空，会短暂等待后补扫一次，
 * 覆盖事务可见性或提交瞬间触发过早造成的空扫窗口。
 *
 * <p>幂等：派发内部用乐观锁抢占事件（claimEvent），即便立即触发与定时任务并发也不会重复派发。
 * 合并标志把突发提交合并为尽量少的派发运行，减少冗余扫描；合并不会丢事件——已提交的事件
 * 总会被当前或后续某次运行扫到。
 */
@Component
@Slf4j
public class OrderEventDispatchTrigger {
    private static final int DEFAULT_BATCH_SIZE = 50;
    private static final long EMPTY_DISPATCH_FOLLOW_UP_DELAY_MILLIS = 300L;

    private final OrderEventDispatcher dispatcher;
    private final Executor executor;
    private final int batchSize;
    // 派发运行的合并标志：已排队但尚未开始查询的运行会吸收后续触发，避免突发时重复扫描。
    private final AtomicBoolean scheduled = new AtomicBoolean(false);

    @Autowired
    public OrderEventDispatchTrigger(
            OrderEventDispatcher dispatcher,
            @Qualifier(EVENT_DISPATCH_EXECUTOR) Executor executor
    ) {
        this(dispatcher, executor, DEFAULT_BATCH_SIZE);
    }

    // 测试用：注入同步 executor 与自定义批量大小。
    OrderEventDispatchTrigger(OrderEventDispatcher dispatcher, Executor executor, int batchSize) {
        this.dispatcher = dispatcher;
        this.executor = executor;
        this.batchSize = batchSize;
    }

    /**
     * 请求一次尽快的派发。若当前处于事务中，注册 afterCommit 钩子在提交后触发；
     * 否则（无事务上下文，如兜底调用）直接异步触发。
     */
    public void requestDispatch() {
        boolean syncActive = TransactionSynchronizationManager.isSynchronizationActive();
        log.info("[dispatch-trigger] requestDispatch called, synchronizationActive={}", syncActive);
        if (syncActive) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    log.info("[dispatch-trigger] afterCommit fired, submitting dispatch");
                    submit();
                }
            });
        } else {
            submit();
        }
    }

    /** 供短周期定时轮询触发，不在调度线程内执行远程派发。 */
    public void requestScheduledDispatch() {
        submit();
    }

    private void submit() {
        // 已有排队未启动的运行则合并，避免重复提交。
        if (!scheduled.compareAndSet(false, true)) {
            return;
        }
        try {
            executor.execute(this::runDispatch);
        } catch (RejectedExecutionException ex) {
            // 线程池已关闭（如应用停机）：复位标志，交由定时任务兜底。
            scheduled.set(false);
            log.warn("Order event dispatch rejected, will fall back to scheduled task, reason={}", ex.getMessage());
        }
    }

    private void runDispatch() {
        // 先复位：本次运行开始后到来的触发应能安排新的运行（可能有更新的事件）。
        scheduled.set(false);
        try {
            int dispatched = dispatcher.dispatchDueEvents(LocalDateTime.now(), batchSize);
            log.info("[dispatch-trigger] immediate dispatch ran, dispatched={}", dispatched);
            if (dispatched == 0) {
                runEmptyDispatchFollowUp();
            }
            // Drain full batches even after arrivals stop; do not add a 5-second pause per batch.
            while (dispatched >= batchSize && !Thread.currentThread().isInterrupted()) {
                dispatched = dispatcher.dispatchDueEvents(LocalDateTime.now(), batchSize);
                log.info("[dispatch-trigger] backlog dispatch ran, dispatched={}", dispatched);
            }
        } catch (Exception ex) {
            // 兜底定时任务仍会重试，这里失败不影响业务主流程。
            log.warn("Immediate order event dispatch failed, will retry via scheduled task, reason={}", ex.getMessage());
        }
    }

    private void runEmptyDispatchFollowUp() {
        sleepBeforeFollowUp();
        try {
            int dispatched = dispatcher.dispatchDueEvents(LocalDateTime.now(), batchSize);
            log.info("[dispatch-trigger] empty dispatch follow-up ran, dispatched={}", dispatched);
        } catch (Exception ex) {
            log.warn("Follow-up order event dispatch failed, will retry via scheduled task, reason={}", ex.getMessage());
        }
    }

    private void sleepBeforeFollowUp() {
        try {
            Thread.sleep(EMPTY_DISPATCH_FOLLOW_UP_DELAY_MILLIS);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }

}
