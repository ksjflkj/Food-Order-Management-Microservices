package com.foodorder.seckill.config;

import java.time.Duration;
import java.util.Arrays;

/**
 * RocketMQ retry budget used by the seckill order and DLQ consumers.
 *
 * <p>The broker preserves {@code reconsumeTimes} when moving a message into
 * the DLQ. The primary chain therefore enters the DLQ at
 * {@code MAIN_MAX_RECONSUME_TIMES + 1}; the exact broker delay window must use
 * that offset. Retention keeps a deliberately conservative fallback window
 * for broker/client version drift; neither window includes an arbitrarily long
 * outage, queue backlog or message processing time.
 */
public final class SeckillMqRetryBudget {
    public static final int MAIN_MAX_RECONSUME_TIMES = 8;
    public static final int DLQ_MAX_RECONSUME_TIMES = 16;
    public static final int DLQ_ENTRY_RECONSUME_TIMES = MAIN_MAX_RECONSUME_TIMES + 1;

    private static final long[] RETRY_DELAYS_SECONDS = {
            10, 30, 60, 120, 180, 240, 300, 360,
            420, 480, 540, 600, 1200, 1800, 3600, 7200
    };

    public static final Duration MAIN_BROKER_DELAY_WINDOW = retryBackoff(
            0, MAIN_MAX_RECONSUME_TIMES);
    public static final Duration DLQ_BROKER_DELAY_WINDOW = retryBackoff(
            DLQ_ENTRY_RECONSUME_TIMES, DLQ_MAX_RECONSUME_TIMES);
    public static final Duration BROKER_DELAY_WINDOW = MAIN_BROKER_DELAY_WINDOW.plus(
            DLQ_BROKER_DELAY_WINDOW);
    /**
     * Conservative fallback that treats the DLQ delay sequence as restarting
     * at level 3. Startup retention validation uses this window.
     */
    public static final Duration RETENTION_BUDGET = retryBackoff(
            0, MAIN_MAX_RECONSUME_TIMES).plus(retryBackoff(0, DLQ_MAX_RECONSUME_TIMES));
    /** Compatibility alias for callers that used the old name. */
    public static final Duration WORST_CASE_BACKOFF = RETENTION_BUDGET;

    private SeckillMqRetryBudget() {
    }

    static Duration retryBackoff(int firstReconsumeTimes, int maxReconsumeTimes) {
        if (firstReconsumeTimes < 0
                || maxReconsumeTimes < firstReconsumeTimes
                || maxReconsumeTimes > RETRY_DELAYS_SECONDS.length) {
            throw new IllegalArgumentException("unsupported reconsume range: "
                    + firstReconsumeTimes + ".." + maxReconsumeTimes);
        }
        return Duration.ofSeconds(Arrays.stream(
                RETRY_DELAYS_SECONDS, firstReconsumeTimes, maxReconsumeTimes).sum());
    }
}
