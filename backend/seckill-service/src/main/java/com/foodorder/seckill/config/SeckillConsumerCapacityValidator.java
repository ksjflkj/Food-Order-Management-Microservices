package com.foodorder.seckill.config;

import org.springframework.beans.factory.InitializingBean;
import org.springframework.stereotype.Component;

/**
 * Fails startup when the local MQ worker budget can consume the DB pool.
 *
 * <p>This is deliberately a per-instance check.  It does not claim to enforce
 * a cluster-wide write budget; replicas must still be sized and rate-limited
 * as a deployment unit.
 */
@Component
public class SeckillConsumerCapacityValidator implements InitializingBean {
    /** Connections kept available for HTTP requests, schedulers and repair work. */
    public static final int RESERVED_NON_MQ_CONNECTIONS = 5;
    /** Cached messages are bounded relative to the DB pool to avoid a large local backlog. */
    public static final int MAX_PREFETCH_PER_DB_CONNECTION = 8;

    private final SeckillMqConsumerProperties consumerProperties;
    private final SeckillDbPoolProperties dbPoolProperties;

    public SeckillConsumerCapacityValidator(
            SeckillMqConsumerProperties consumerProperties,
            SeckillDbPoolProperties dbPoolProperties) {
        this.consumerProperties = consumerProperties;
        this.dbPoolProperties = dbPoolProperties;
    }

    @Override
    public void afterPropertiesSet() {
        int consumerThreads = consumerProperties.mainThreads()
                + consumerProperties.dlqThreads();
        int requiredPoolSize = consumerThreads + RESERVED_NON_MQ_CONNECTIONS;
        if (dbPoolProperties.maximumPoolSize() < requiredPoolSize) {
            throw new IllegalStateException(
                    "spring.datasource.hikari.maximum-pool-size="
                            + dbPoolProperties.maximumPoolSize()
                            + " must be at least " + requiredPoolSize
                            + " for foodorder.seckill.mq-consumer.main-threads="
                            + consumerProperties.mainThreads()
                            + " and foodorder.seckill.mq-consumer.dlq-threads="
                            + consumerProperties.dlqThreads()
                            + " (" + consumerThreads + " MQ consumer threads plus "
                            + RESERVED_NON_MQ_CONNECTIONS + " non-MQ connections)");
        }

        long totalPrefetch = (long) consumerProperties.mainPrefetchMessages()
                + consumerProperties.dlqPrefetchMessages();
        long prefetchBudget = (long) dbPoolProperties.maximumPoolSize()
                * MAX_PREFETCH_PER_DB_CONNECTION;
        if (totalPrefetch > prefetchBudget) {
            throw new IllegalStateException(
                    "foodorder.seckill.mq-consumer.main-prefetch-messages="
                            + consumerProperties.mainPrefetchMessages()
                            + " plus foodorder.seckill.mq-consumer.dlq-prefetch-messages="
                            + consumerProperties.dlqPrefetchMessages()
                            + " must not exceed " + prefetchBudget
                            + " messages for spring.datasource.hikari.maximum-pool-size="
                            + dbPoolProperties.maximumPoolSize()
                            + " (" + MAX_PREFETCH_PER_DB_CONNECTION
                            + " messages per DB connection)");
        }
    }
}
