package com.foodorder.seckill.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.ConstructorBinding;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;

@ConfigurationProperties(prefix = "foodorder.seckill")
public record SeckillProperties(
        @DefaultValue("6h") Duration resultTtl,
        @DefaultValue("200") double consumePermitsPerSecond,
        @DefaultValue("seckill-order-topic") String topic,
        @DefaultValue("seckill-consumer") String consumerGroup,
        @DefaultValue("seckill-dlq-consumer") String dlqConsumerGroup,
        @DefaultValue("1000") int maxActivityStock,
        @DefaultValue("0s") Duration minReviewLeadTime,
        @DefaultValue("100") int scheduleBatchSize,
        @DefaultValue("50") int stockReservationBatchSize,
        @DefaultValue("5s") Duration stockReservationScanDelay,
        @DefaultValue("5") int stockReservationMaxAttempts,
        @DefaultValue("5s") Duration stockReservationRetryBase,
        @DefaultValue("5m") Duration stockReservationRetryMax,
        @DefaultValue("45s") Duration stockReservationLeaseDuration,
        @DefaultValue("100") int materializeBatchSize,
        @DefaultValue("5s") Duration materializeScanDelay,
        @DefaultValue("30s") Duration materializeLeaseDuration,
        @DefaultValue("5s") Duration materializeRetryBase,
        @DefaultValue("5m") Duration materializeRetryMax,
        @DefaultValue("100") int releaseBatchSize,
        @DefaultValue("5s") Duration releaseScanDelay,
        @DefaultValue("30s") Duration releaseLeaseDuration,
        @DefaultValue("5s") Duration releaseRetryBase,
        @DefaultValue("5m") Duration releaseRetryMax,
        @DefaultValue("50") int stockReleaseBatchSize,
        @DefaultValue("5s") Duration stockReleaseScanDelay,
        @DefaultValue("24h") Duration stateRetention,
        @DefaultValue("1") int maxCancellationRebuys,
        @DefaultValue("30s") Duration cancellationCooldown,
        /** 未决预留对账收敛的延迟：活动结束超过该时长后才允许把差额记为失败。 */
        @DefaultValue("12h") Duration pendingReconcileDelay,
        @DefaultValue("5") int warmupMaxAttempts,
        @DefaultValue("5s") Duration warmupRetryBase,
        @DefaultValue("5m") Duration warmupRetryMax) {
    public SeckillProperties(Duration resultTtl, double consumePermitsPerSecond,
                             String topic, String consumerGroup, String dlqConsumerGroup,
                             int maxActivityStock, Duration minReviewLeadTime,
                             int scheduleBatchSize) {
        this(resultTtl, consumePermitsPerSecond, topic, consumerGroup, dlqConsumerGroup,
                maxActivityStock, minReviewLeadTime, scheduleBatchSize,
                50, Duration.ofSeconds(5));
    }

    public SeckillProperties(Duration resultTtl, double consumePermitsPerSecond,
                             String topic, String consumerGroup, String dlqConsumerGroup,
                             int maxActivityStock, Duration minReviewLeadTime,
                             int scheduleBatchSize, int stockReservationBatchSize,
                             Duration stockReservationScanDelay) {
        this(resultTtl, consumePermitsPerSecond, topic, consumerGroup, dlqConsumerGroup,
                maxActivityStock, minReviewLeadTime, scheduleBatchSize,
                stockReservationBatchSize, stockReservationScanDelay,
                5, Duration.ofSeconds(5), Duration.ofMinutes(5), Duration.ofSeconds(45),
                100, Duration.ofSeconds(5), Duration.ofSeconds(30),
                Duration.ofSeconds(5), Duration.ofMinutes(5),
                100, Duration.ofSeconds(5), Duration.ofSeconds(30),
                Duration.ofSeconds(5), Duration.ofMinutes(5),
                50, Duration.ofSeconds(5), Duration.ofHours(24),
                1, Duration.ofSeconds(30), Duration.ofHours(12),
                5, Duration.ofSeconds(5), Duration.ofMinutes(5));
    }

    public SeckillProperties(Duration resultTtl, double consumePermitsPerSecond,
                             String topic, String consumerGroup, String dlqConsumerGroup,
                             int maxActivityStock, Duration minReviewLeadTime,
                             int scheduleBatchSize, int stockReservationBatchSize,
                             Duration stockReservationScanDelay, int materializeBatchSize,
                             Duration materializeScanDelay, Duration materializeLeaseDuration,
                             Duration materializeRetryBase, Duration materializeRetryMax) {
        this(resultTtl, consumePermitsPerSecond, topic, consumerGroup, dlqConsumerGroup,
                maxActivityStock, minReviewLeadTime, scheduleBatchSize,
                stockReservationBatchSize, stockReservationScanDelay,
                5, Duration.ofSeconds(5), Duration.ofMinutes(5), Duration.ofSeconds(45),
                materializeBatchSize, materializeScanDelay, materializeLeaseDuration,
                materializeRetryBase, materializeRetryMax,
                100, Duration.ofSeconds(5), Duration.ofSeconds(30),
                Duration.ofSeconds(5), Duration.ofMinutes(5),
                50, Duration.ofSeconds(5), Duration.ofHours(24),
                1, Duration.ofSeconds(30), Duration.ofHours(12),
                5, Duration.ofSeconds(5), Duration.ofMinutes(5));
    }

    public SeckillProperties(Duration resultTtl, double consumePermitsPerSecond,
                             String topic, String consumerGroup, String dlqConsumerGroup,
                             int maxActivityStock, Duration minReviewLeadTime,
                             int scheduleBatchSize, int stockReservationBatchSize,
                             Duration stockReservationScanDelay, int materializeBatchSize,
                             Duration materializeScanDelay, Duration materializeLeaseDuration,
                             Duration materializeRetryBase, Duration materializeRetryMax,
                             int releaseBatchSize, Duration releaseScanDelay,
                             Duration releaseLeaseDuration, Duration releaseRetryBase,
                             Duration releaseRetryMax) {
        this(resultTtl, consumePermitsPerSecond, topic, consumerGroup, dlqConsumerGroup,
                maxActivityStock, minReviewLeadTime, scheduleBatchSize,
                stockReservationBatchSize, stockReservationScanDelay,
                5, Duration.ofSeconds(5), Duration.ofMinutes(5), Duration.ofSeconds(45),
                materializeBatchSize, materializeScanDelay, materializeLeaseDuration,
                materializeRetryBase, materializeRetryMax,
                releaseBatchSize, releaseScanDelay, releaseLeaseDuration,
                releaseRetryBase, releaseRetryMax,
                50, Duration.ofSeconds(5), Duration.ofHours(24),
                1, Duration.ofSeconds(30), Duration.ofHours(12),
                5, Duration.ofSeconds(5), Duration.ofMinutes(5));
    }

    public SeckillProperties(Duration resultTtl, double consumePermitsPerSecond,
                             String topic, String consumerGroup, String dlqConsumerGroup,
                             int maxActivityStock, Duration minReviewLeadTime,
                             int scheduleBatchSize, int stockReservationBatchSize,
                             Duration stockReservationScanDelay, int materializeBatchSize,
                             Duration materializeScanDelay, Duration materializeLeaseDuration,
                             Duration materializeRetryBase, Duration materializeRetryMax,
                             int releaseBatchSize, Duration releaseScanDelay,
                             Duration releaseLeaseDuration, Duration releaseRetryBase,
                             Duration releaseRetryMax, int stockReleaseBatchSize,
                             Duration stockReleaseScanDelay, Duration stateRetention,
                             int maxCancellationRebuys, Duration cancellationCooldown,
                             Duration pendingReconcileDelay) {
        this(resultTtl, consumePermitsPerSecond, topic, consumerGroup, dlqConsumerGroup,
                maxActivityStock, minReviewLeadTime, scheduleBatchSize,
                stockReservationBatchSize, stockReservationScanDelay,
                5, Duration.ofSeconds(5), Duration.ofMinutes(5), Duration.ofSeconds(45),
                materializeBatchSize, materializeScanDelay, materializeLeaseDuration,
                materializeRetryBase, materializeRetryMax,
                releaseBatchSize, releaseScanDelay, releaseLeaseDuration,
                releaseRetryBase, releaseRetryMax,
                stockReleaseBatchSize, stockReleaseScanDelay, stateRetention,
                maxCancellationRebuys, cancellationCooldown, pendingReconcileDelay,
                5, Duration.ofSeconds(5), Duration.ofMinutes(5));
    }

    @ConstructorBinding
    public SeckillProperties {
        if (resultTtl == null || resultTtl.isZero() || resultTtl.isNegative()) {
            throw new IllegalArgumentException("resultTtl must be positive");
        }
        if (scheduleBatchSize <= 0) throw new IllegalArgumentException("scheduleBatchSize must be positive");
        if (stockReservationBatchSize <= 0) {
            throw new IllegalArgumentException("stockReservationBatchSize must be positive");
        }
        if (stockReservationScanDelay == null || stockReservationScanDelay.isZero()
                || stockReservationScanDelay.isNegative()) {
            throw new IllegalArgumentException("stockReservationScanDelay must be positive");
        }
        if (stockReservationMaxAttempts <= 0) {
            throw new IllegalArgumentException("stockReservationMaxAttempts must be positive");
        }
        requireWholeSecond(stockReservationRetryBase, "stockReservationRetryBase");
        requireWholeSecond(stockReservationRetryMax, "stockReservationRetryMax");
        if (stockReservationRetryMax.compareTo(stockReservationRetryBase) < 0) {
            throw new IllegalArgumentException(
                    "stockReservationRetryMax must not be less than stockReservationRetryBase");
        }
        requireWholeSecond(stockReservationLeaseDuration, "stockReservationLeaseDuration");
        if (materializeBatchSize <= 0) {
            throw new IllegalArgumentException("materializeBatchSize must be positive");
        }
        requirePositive(materializeScanDelay, "materializeScanDelay");
        requireWholeSecond(materializeLeaseDuration, "materializeLeaseDuration");
        requireWholeSecond(materializeRetryBase, "materializeRetryBase");
        requireWholeSecond(materializeRetryMax, "materializeRetryMax");
        if (materializeRetryMax.compareTo(materializeRetryBase) < 0) {
            throw new IllegalArgumentException("materializeRetryMax must not be less than materializeRetryBase");
        }
        if (releaseBatchSize <= 0) {
            throw new IllegalArgumentException("releaseBatchSize must be positive");
        }
        requirePositive(releaseScanDelay, "releaseScanDelay");
        requireWholeSecond(releaseLeaseDuration, "releaseLeaseDuration");
        requireWholeSecond(releaseRetryBase, "releaseRetryBase");
        requireWholeSecond(releaseRetryMax, "releaseRetryMax");
        if (releaseRetryMax.compareTo(releaseRetryBase) < 0) {
            throw new IllegalArgumentException(
                    "releaseRetryMax must not be less than releaseRetryBase");
        }
        if (stockReleaseBatchSize <= 0) {
            throw new IllegalArgumentException("stockReleaseBatchSize must be positive");
        }
        requirePositive(stockReleaseScanDelay, "stockReleaseScanDelay");
        requirePositive(stateRetention, "stateRetention");
        if (maxCancellationRebuys < 0) {
            throw new IllegalArgumentException("maxCancellationRebuys must not be negative");
        }
        requireWholeSecond(cancellationCooldown, "cancellationCooldown");
        requirePositive(pendingReconcileDelay, "pendingReconcileDelay");
        if (warmupMaxAttempts <= 0) {
            throw new IllegalArgumentException("warmupMaxAttempts must be positive");
        }
        requireWholeSecond(warmupRetryBase, "warmupRetryBase");
        requireWholeSecond(warmupRetryMax, "warmupRetryMax");
        if (warmupRetryMax.compareTo(warmupRetryBase) < 0) {
            throw new IllegalArgumentException("warmupRetryMax must not be less than warmupRetryBase");
        }
    }

    private static void requirePositive(Duration value, String name) {
        if (value == null || value.isZero() || value.isNegative()) {
            throw new IllegalArgumentException(name + " must be positive");
        }
    }

    private static void requireWholeSecond(Duration value, String name) {
        requirePositive(value, name);
        if (value.compareTo(Duration.ofSeconds(1)) < 0 || value.getNano() != 0) {
            throw new IllegalArgumentException(name + " must be a whole number of seconds");
        }
    }
}
