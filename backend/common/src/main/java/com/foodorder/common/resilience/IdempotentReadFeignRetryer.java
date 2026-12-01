package com.foodorder.common.resilience;

import feign.Request;
import feign.RetryableException;
import feign.Retryer;

import java.time.Duration;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.LongSupplier;

public final class IdempotentReadFeignRetryer implements Retryer {
    private static final int MAX_ATTEMPTS = 2;
    private static final Duration MAX_CONFIGURED_BACKOFF = Duration.ofSeconds(1);

    private final long minBackoffMillis;
    private final long maxBackoffMillis;
    private final LongSupplier currentTimeMillis;
    private final BackoffSelector backoffSelector;
    private final Sleeper sleeper;
    private int attempt;

    public IdempotentReadFeignRetryer(FeignReadRetryProperties properties) {
        this(
                requireMillis(properties.getMinBackoff(), "min-backoff"),
                requireMillis(properties.getMaxBackoff(), "max-backoff"),
                System::currentTimeMillis,
                (lower, upper) -> ThreadLocalRandom.current().nextLong(lower, upper + 1),
                Thread::sleep,
                1
        );
        if (maxBackoffMillis < minBackoffMillis) {
            throw new IllegalArgumentException(
                    "foodorder.feign.read-retry.max-backoff must not be less than min-backoff");
        }
        if (maxBackoffMillis > MAX_CONFIGURED_BACKOFF.toMillis()) {
            throw new IllegalArgumentException(
                    "foodorder.feign.read-retry.max-backoff must not exceed "
                            + MAX_CONFIGURED_BACKOFF);
        }
    }

    IdempotentReadFeignRetryer(
            long minBackoffMillis,
            long maxBackoffMillis,
            LongSupplier currentTimeMillis,
            BackoffSelector backoffSelector,
            Sleeper sleeper,
            int attempt
    ) {
        this.minBackoffMillis = minBackoffMillis;
        this.maxBackoffMillis = maxBackoffMillis;
        this.currentTimeMillis = currentTimeMillis;
        this.backoffSelector = backoffSelector;
        this.sleeper = sleeper;
        this.attempt = attempt;
    }

    @Override
    public void continueOrPropagate(RetryableException exception) {
        if (!isIdempotentRead(exception.method())
                || !isRetryableFailure(exception)
                || attempt >= MAX_ATTEMPTS) {
            throw exception;
        }

        long lowerBound = minBackoffMillis;
        Long retryAfter = exception.retryAfter();
        if (retryAfter != null) {
            long requestedDelay = Math.max(0, retryAfter - currentTimeMillis.getAsLong());
            if (requestedDelay > maxBackoffMillis) {
                throw exception;
            }
            lowerBound = Math.max(lowerBound, requestedDelay);
        }

        attempt++;
        try {
            sleeper.sleep(backoffSelector.select(lowerBound, maxBackoffMillis));
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw exception;
        }
    }

    @Override
    public Retryer clone() {
        return new IdempotentReadFeignRetryer(
                minBackoffMillis,
                maxBackoffMillis,
                currentTimeMillis,
                backoffSelector,
                sleeper,
                1
        );
    }

    public int maxAttempts() {
        return MAX_ATTEMPTS;
    }

    public Duration maxBackoff() {
        return Duration.ofMillis(maxBackoffMillis);
    }

    private static boolean isIdempotentRead(Request.HttpMethod method) {
        return method == Request.HttpMethod.GET || method == Request.HttpMethod.HEAD;
    }

    private static boolean isRetryableFailure(RetryableException exception) {
        int status = exception.status();
        if (status == -1) return true;
        return exception.retryAfter() != null
                && (status == 502 || status == 503 || status == 504);
    }

    private static long requireMillis(Duration duration, String property) {
        if (duration == null || duration.isZero() || duration.isNegative()
                || duration.toMillis() == 0) {
            throw new IllegalArgumentException(
                    "foodorder.feign.read-retry." + property + " must be at least 1ms");
        }
        return duration.toMillis();
    }

    @FunctionalInterface
    interface BackoffSelector {
        long select(long lowerInclusive, long upperInclusive);
    }

    @FunctionalInterface
    interface Sleeper {
        void sleep(long millis) throws InterruptedException;
    }
}
