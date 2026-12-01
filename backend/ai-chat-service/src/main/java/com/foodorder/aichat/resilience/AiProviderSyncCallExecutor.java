package com.foodorder.aichat.resilience;

import com.foodorder.aichat.config.AiProviderSyncCallProperties;

import java.time.Duration;
import java.util.Objects;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.FutureTask;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Runs blocking provider calls on a bounded executor with one request deadline.
 * Cancellation is best-effort; the provider transport timeout remains the worker
 * release boundary when a blocking client ignores interruption.
 */
public final class AiProviderSyncCallExecutor implements AutoCloseable {
    private final Executor executor;
    private final Duration deadline;
    private final ExecutorService ownedExecutor;

    public AiProviderSyncCallExecutor(
            Executor executor,
            Duration deadline
    ) {
        this(executor, deadline, null);
    }

    private AiProviderSyncCallExecutor(
            Executor executor,
            Duration deadline,
            ExecutorService ownedExecutor
    ) {
        this.executor = Objects.requireNonNull(executor, "executor");
        this.deadline = requirePositive(deadline);
        this.ownedExecutor = ownedExecutor;
    }

    /**
     * Creates an inline adapter for local/test compatibility.
     *
     * <p>This adapter does not enforce a deadline while a blocking invocation is running. Spring
     * production wiring must use {@link #bounded(AiProviderSyncCallProperties)}.</p>
     */
    public static AiProviderSyncCallExecutor direct(Duration deadline) {
        return new AiProviderSyncCallExecutor(Runnable::run, deadline);
    }

    public static AiProviderSyncCallExecutor bounded(AiProviderSyncCallProperties properties) {
        int maxConcurrentCalls = properties.getMaxConcurrentCalls();
        java.util.concurrent.ThreadPoolExecutor executor = new java.util.concurrent.ThreadPoolExecutor(
                maxConcurrentCalls,
                maxConcurrentCalls,
                0L,
                TimeUnit.MILLISECONDS,
                new java.util.concurrent.SynchronousQueue<>(),
                runnable -> {
                    Thread thread = new Thread(runnable, "ai-provider-sync");
                    thread.setDaemon(true);
                    return thread;
                },
                new java.util.concurrent.ThreadPoolExecutor.AbortPolicy()
        );
        return new AiProviderSyncCallExecutor(executor, properties.getDeadline(), executor);
    }

    public <T> T execute(Callable<T> invocation)
            throws InterruptedException, ExecutionException, TimeoutException, RejectedExecutionException {
        FutureTask<T> task = new FutureTask<>(Objects.requireNonNull(invocation, "invocation"));
        executor.execute(task);
        try {
            return task.get(deadline.toNanos(), TimeUnit.NANOSECONDS);
        } catch (TimeoutException | InterruptedException failure) {
            task.cancel(true);
            if (failure instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            throw failure;
        }
    }

    public Duration getDeadline() {
        return deadline;
    }

    @Override
    public void close() {
        if (ownedExecutor != null) {
            ownedExecutor.shutdownNow();
        }
    }

    private static Duration requirePositive(Duration value) {
        if (value == null || value.isZero() || value.isNegative()) {
            throw new IllegalArgumentException("AI provider sync call deadline must be greater than 0");
        }
        try {
            if (value.toNanos() <= 0) {
                throw new IllegalArgumentException("AI provider sync call deadline is too large");
            }
        } catch (ArithmeticException overflow) {
            throw new IllegalArgumentException("AI provider sync call deadline is too large", overflow);
        }
        return value;
    }
}
