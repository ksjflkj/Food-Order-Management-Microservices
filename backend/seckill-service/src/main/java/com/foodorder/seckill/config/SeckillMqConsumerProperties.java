package com.foodorder.seckill.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.ConstructorBinding;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties(prefix = "foodorder.seckill.mq-consumer")
public record SeckillMqConsumerProperties(
        @DefaultValue("4") int mainThreads,
        @DefaultValue("64") int mainPrefetchMessages,
        @DefaultValue("1") int dlqThreads,
        @DefaultValue("8") int dlqPrefetchMessages) {
    public static final int DEFAULT_MAIN_THREADS = 4;
    public static final int DEFAULT_DLQ_THREADS = 1;
    private static final int MAX_PREFETCH_PER_THREAD = 16;

    @ConstructorBinding
    public SeckillMqConsumerProperties {
        requireThreadCount(mainThreads, "mainThreads");
        requirePrefetch(mainPrefetchMessages, mainThreads, "mainPrefetchMessages");
        requireThreadCount(dlqThreads, "dlqThreads");
        requirePrefetch(dlqPrefetchMessages, dlqThreads, "dlqPrefetchMessages");
    }

    public static SeckillMqConsumerProperties defaults() {
        return new SeckillMqConsumerProperties(
                DEFAULT_MAIN_THREADS, 64, DEFAULT_DLQ_THREADS, 8);
    }

    private static void requireThreadCount(int value, String name) {
        if (value <= 0 || value > 64) {
            throw new IllegalArgumentException(name + " must be between 1 and 64");
        }
    }

    private static void requirePrefetch(int value, int threads, String name) {
        int maxPrefetch = Math.min(65535, threads * MAX_PREFETCH_PER_THREAD);
        if (value < threads || value > maxPrefetch) {
            throw new IllegalArgumentException(name + " must be between the thread count and "
                    + maxPrefetch + " (16 messages per consumer thread)");
        }
    }
}
