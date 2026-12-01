package com.foodorder.aichat.assistant;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.Future;
import java.util.concurrent.FutureTask;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;

/**
 * Creates request-scoped, bounded fan-out groups with one absolute deadline.
 */
public final class AssistantRemoteFanout {
    public static final Duration DEFAULT_DEADLINE = Duration.ofSeconds(4);

    private final Executor executor;
    private final long deadlineNanos;

    public AssistantRemoteFanout(Executor executor) {
        this(executor, DEFAULT_DEADLINE);
    }

    public AssistantRemoteFanout(Executor executor, Duration deadline) {
        this.executor = Objects.requireNonNull(executor, "executor");
        this.deadlineNanos = requirePositiveDeadline(deadline);
    }

    public Scope openScope() {
        return new Scope(executor, System.nanoTime() + deadlineNanos);
    }

    private static long requirePositiveDeadline(Duration deadline) {
        if (deadline == null || deadline.isZero() || deadline.isNegative()) {
            throw new IllegalArgumentException("assistant remote fanout deadline must be positive");
        }
        return deadline.toNanos();
    }

    public static final class Scope implements AutoCloseable {
        private final Executor executor;
        private final long deadlineNanos;
        private final List<FutureTask<?>> submittedTasks = new ArrayList<>();
        private final BlockingQueue<FutureTask<?>> completedTasks = new LinkedBlockingQueue<>();
        private int observedCompletions;

        private Scope(Executor executor, long deadlineNanos) {
            this.executor = executor;
            this.deadlineNanos = deadlineNanos;
        }

        public <T> FutureTask<T> submit(Supplier<T> invocation) throws TimeoutException {
            requireTimeRemaining();
            FutureTask<T> task = new FutureTask<>(invocation::get) {
                @Override
                protected void done() {
                    completedTasks.add(this);
                }
            };
            submittedTasks.add(task);
            try {
                executor.execute(task);
            } catch (RuntimeException rejected) {
                submittedTasks.remove(task);
                throw rejected;
            }
            requireTimeRemaining();
            return task;
        }

        /**
         * Waits for every task submitted so far. The same scope may submit another phase afterwards.
         */
        public void awaitAllSubmitted() throws InterruptedException, ExecutionException, TimeoutException {
            int expectedCompletions = submittedTasks.size();
            while (observedCompletions < expectedCompletions) {
                long remainingNanos = remainingNanos();
                if (remainingNanos <= 0) {
                    throw new TimeoutException("assistant remote fanout deadline exceeded");
                }
                FutureTask<?> completed = completedTasks.poll(remainingNanos, TimeUnit.NANOSECONDS);
                if (completed == null || remainingNanos() <= 0) {
                    throw new TimeoutException("assistant remote fanout deadline exceeded");
                }
                observedCompletions++;
                completedValue(completed);
            }
        }

        /** Waits for all currently submitted tasks without treating a task failure as a group failure. */
        public void awaitAllSettled() throws InterruptedException, TimeoutException {
            int expectedCompletions = submittedTasks.size();
            while (observedCompletions < expectedCompletions) {
                long remainingNanos = remainingNanos();
                if (remainingNanos <= 0) {
                    throw new TimeoutException("assistant remote fanout deadline exceeded");
                }
                FutureTask<?> completed = completedTasks.poll(remainingNanos, TimeUnit.NANOSECONDS);
                if (completed == null || remainingNanos() <= 0) {
                    throw new TimeoutException("assistant remote fanout deadline exceeded");
                }
                observedCompletions++;
            }
        }

        public <T> T completedValue(Future<T> future) throws InterruptedException, ExecutionException {
            try {
                return future.get();
            } catch (CancellationException cancelled) {
                throw cancelled;
            }
        }

        public void cancelUnfinished() {
            submittedTasks.stream()
                    .filter(task -> !task.isDone())
                    .forEach(task -> task.cancel(true));
        }

        @Override
        public void close() {
            cancelUnfinished();
        }

        private void requireTimeRemaining() throws TimeoutException {
            if (remainingNanos() <= 0) {
                throw new TimeoutException("assistant remote fanout deadline exceeded");
            }
        }

        private long remainingNanos() {
            return deadlineNanos - System.nanoTime();
        }
    }
}
