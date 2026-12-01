package com.foodorder.seckill.metrics;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;

import java.util.EnumMap;
import java.util.Map;

@Component
public class SeckillDlqReplayMetrics {
    public static final String BATCH_METRIC = "foodorder.seckill.dlq.replay.batches";
    public static final String MESSAGE_METRIC = "foodorder.seckill.dlq.replay.messages";

    private final Map<BatchOutcome, Counter> batchCounters = new EnumMap<>(BatchOutcome.class);
    private final Map<MessageOutcome, Counter> messageCounters =
            new EnumMap<>(MessageOutcome.class);

    public SeckillDlqReplayMetrics(MeterRegistry registry) {
        for (BatchOutcome outcome : BatchOutcome.values()) {
            batchCounters.put(outcome, Counter.builder(BATCH_METRIC)
                    .description("Controlled seckill DLQ replay batches by terminal outcome")
                    .tag("outcome", outcome.tagValue)
                    .register(registry));
        }
        for (MessageOutcome outcome : MessageOutcome.values()) {
            messageCounters.put(outcome, Counter.builder(MESSAGE_METRIC)
                    .description("Controlled seckill DLQ replay messages by terminal outcome")
                    .tag("outcome", outcome.tagValue)
                    .register(registry));
        }
    }

    public void recordCompletedBatch(int replayedCount, int failedCount) {
        BatchOutcome outcome = failedCount == 0
                ? BatchOutcome.COMPLETED
                : replayedCount == 0 ? BatchOutcome.FAILED : BatchOutcome.PARTIAL_FAILED;
        record(outcome, replayedCount, failedCount);
    }

    public void recordAbortedBatch(int replayedCount, int failedCount) {
        record(BatchOutcome.FAILED, replayedCount, failedCount);
    }

    private void record(BatchOutcome outcome, int replayedCount, int failedCount) {
        batchCounters.get(outcome).increment();
        if (replayedCount > 0) {
            messageCounters.get(MessageOutcome.REPLAYED).increment(replayedCount);
        }
        if (failedCount > 0) {
            messageCounters.get(MessageOutcome.FAILED).increment(failedCount);
        }
    }

    public enum BatchOutcome {
        COMPLETED("completed"),
        PARTIAL_FAILED("partial_failed"),
        FAILED("failed");

        private final String tagValue;

        BatchOutcome(String tagValue) {
            this.tagValue = tagValue;
        }
    }

    public enum MessageOutcome {
        REPLAYED("replayed"),
        FAILED("failed");

        private final String tagValue;

        MessageOutcome(String tagValue) {
            this.tagValue = tagValue;
        }
    }
}
