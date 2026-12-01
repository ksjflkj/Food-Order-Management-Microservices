package com.foodorder.seckill.metrics;

import com.foodorder.seckill.service.SeckillCompensationOutcome;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.springframework.stereotype.Component;

import java.util.EnumMap;
import java.util.Map;

@Component
public class SeckillMqMetrics {
    public static final String MESSAGE_METRIC = "foodorder.seckill.mq.messages";
    public static final String PROCESSING_FAILURE_METRIC =
            "foodorder.seckill.mq.processing.failures";
    public static final String PROCESSING_DURATION_METRIC =
            "foodorder.seckill.mq.processing.duration";
    public static final String COMPENSATION_METRIC = "foodorder.seckill.mq.compensation";
    public static final String CLUSTER_BUDGET_METRIC = "foodorder.seckill.mq.cluster_budget";

    private final MeterRegistry registry;
    private final Map<Consumer, Map<Outcome, Counter>> counters = new EnumMap<>(Consumer.class);
    private final Map<Consumer, Counter> processingFailureCounters = new EnumMap<>(Consumer.class);
    private final Map<Consumer, Timer> processingTimers = new EnumMap<>(Consumer.class);
    private final Map<Consumer, Map<CompensationOutcome, Counter>> compensationCounters =
            new EnumMap<>(Consumer.class);
    private final Map<Consumer, Map<ClusterBudgetOutcome, Counter>> clusterBudgetCounters =
            new EnumMap<>(Consumer.class);

    public SeckillMqMetrics(MeterRegistry registry) {
        this.registry = registry;
        for (Consumer consumer : Consumer.values()) {
            Map<Outcome, Counter> outcomeCounters = new EnumMap<>(Outcome.class);
            for (Outcome outcome : Outcome.values()) {
                outcomeCounters.put(outcome, Counter.builder(MESSAGE_METRIC)
                        .description("Seckill MQ messages by fixed consumer and terminal handling outcome")
                        .tag("consumer", consumer.tagValue)
                        .tag("outcome", outcome.tagValue)
                        .register(registry));
            }
            counters.put(consumer, outcomeCounters);
            processingFailureCounters.put(consumer, Counter.builder(PROCESSING_FAILURE_METRIC)
                    .description("Seckill MQ processing failures that cause broker retry")
                    .tag("consumer", consumer.tagValue)
                    .register(registry));
            processingTimers.put(consumer, Timer.builder(PROCESSING_DURATION_METRIC)
                    .description("Seckill MQ end-to-end listener handling duration")
                    .tag("consumer", consumer.tagValue)
                    .register(registry));
            Map<CompensationOutcome, Counter> compensationOutcomeCounters =
                    new EnumMap<>(CompensationOutcome.class);
            for (CompensationOutcome outcome : CompensationOutcome.values()) {
                compensationOutcomeCounters.put(outcome, Counter.builder(COMPENSATION_METRIC)
                        .description("Seckill MQ compensation outcomes")
                        .tag("consumer", consumer.tagValue)
                        .tag("outcome", outcome.tagValue)
                        .register(registry));
            }
            compensationCounters.put(consumer, compensationOutcomeCounters);
            Map<ClusterBudgetOutcome, Counter> budgetOutcomeCounters =
                    new EnumMap<>(ClusterBudgetOutcome.class);
            for (ClusterBudgetOutcome outcome : ClusterBudgetOutcome.values()) {
                budgetOutcomeCounters.put(outcome, Counter.builder(CLUSTER_BUDGET_METRIC)
                        .description("Seckill MQ shared cluster consume budget decisions")
                        .tag("consumer", consumer.tagValue)
                        .tag("outcome", outcome.tagValue)
                        .register(registry));
            }
            clusterBudgetCounters.put(consumer, budgetOutcomeCounters);
        }
    }

    public void record(Consumer consumer, Outcome outcome) {
        counters.get(consumer).get(outcome).increment();
    }

    public void recordProcessingFailure(Consumer consumer) {
        processingFailureCounters.get(consumer).increment();
    }

    public Timer.Sample startProcessing() {
        return Timer.start(registry);
    }

    public void recordProcessingDuration(Consumer consumer, Timer.Sample sample) {
        sample.stop(processingTimers.get(consumer));
    }

    public void recordCompensation(Consumer consumer, SeckillCompensationOutcome outcome) {
        compensationCounters.get(consumer).get(CompensationOutcome.from(outcome)).increment();
    }

    public void recordClusterBudget(Consumer consumer, ClusterBudgetOutcome outcome) {
        clusterBudgetCounters.get(consumer).get(outcome).increment();
    }

    public static SeckillMqMetrics noop() {
        return new SeckillMqMetrics(new SimpleMeterRegistry());
    }

    public enum Consumer {
        MAIN("main"),
        DLQ("dlq");

        private final String tagValue;

        Consumer(String tagValue) {
            this.tagValue = tagValue;
        }
    }

    public enum Outcome {
        PROCESSED("processed"),
        SKIPPED("skipped"),
        REPAIRED("repaired"),
        COMPENSATED("compensated"),
        POISON_DISCARDED("poison_discarded"),
        RETRY("retry");

        private final String tagValue;

        Outcome(String tagValue) {
            this.tagValue = tagValue;
        }
    }

    public enum CompensationOutcome {
        APPLIED("applied"),
        ALREADY_FAILED("already_failed"),
        UNRESOLVED("unresolved");

        private final String tagValue;

        CompensationOutcome(String tagValue) {
            this.tagValue = tagValue;
        }

        private static CompensationOutcome from(
                com.foodorder.seckill.service.SeckillCompensationOutcome outcome
        ) {
            if (outcome == com.foodorder.seckill.service.SeckillCompensationOutcome.APPLIED) {
                return APPLIED;
            }
            if (outcome == com.foodorder.seckill.service.SeckillCompensationOutcome.ALREADY_FAILED) {
                return ALREADY_FAILED;
            }
            return UNRESOLVED;
        }
    }

    public enum ClusterBudgetOutcome {
        DISABLED("disabled"),
        ALLOWED("allowed"),
        REJECTED("rejected"),
        UNAVAILABLE("unavailable");

        private final String tagValue;

        ClusterBudgetOutcome(String tagValue) {
            this.tagValue = tagValue;
        }
    }
}
