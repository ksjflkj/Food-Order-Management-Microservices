package com.foodorder.seckill.mq;

import com.foodorder.seckill.config.SeckillMqConsumerProperties;
import com.foodorder.seckill.config.SeckillMqRetryBudget;
import com.foodorder.seckill.entity.SeckillOrder;
import com.foodorder.seckill.service.SeckillCompensationOutcome;
import com.foodorder.seckill.service.SeckillOrderPersistenceService;
import com.foodorder.seckill.service.SeckillStockService;
import com.foodorder.seckill.metrics.SeckillMqMetrics;
import io.micrometer.core.instrument.Timer;
import lombok.extern.slf4j.Slf4j;
import org.apache.rocketmq.client.consumer.DefaultMQPushConsumer;
import org.apache.rocketmq.spring.annotation.RocketMQMessageListener;
import org.apache.rocketmq.spring.core.RocketMQListener;
import org.apache.rocketmq.spring.core.RocketMQPushConsumerLifecycleListener;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

@Component
@Slf4j
@RocketMQMessageListener(
        topic = "%DLQ%${foodorder.seckill.consumer-group:seckill-consumer}",
        consumerGroup = "${foodorder.seckill.dlq-consumer-group:seckill-dlq-consumer}",
        consumeThreadNumber = SeckillMqConsumerProperties.DEFAULT_DLQ_THREADS,
        consumeThreadMax = SeckillMqConsumerProperties.DEFAULT_DLQ_THREADS,
        maxReconsumeTimes = SeckillMqRetryBudget.DLQ_MAX_RECONSUME_TIMES
)
public class SeckillOrderDeadLetterConsumer implements RocketMQListener<SeckillOrderMessage>,
        RocketMQPushConsumerLifecycleListener {
    private static final String RETRIES_EXHAUSTED_MESSAGE = "消息重试耗尽";
    private static final String RESULT_UPDATE_FAILURE_MESSAGE = "秒杀结果状态更新失败";
    private static final String COMPENSATION_STATE_FAILURE_MESSAGE = "秒杀失败补偿状态异常: ";
    private static final int MAX_PULL_BATCH_SIZE = 8;

    private final SeckillOrderPersistenceService persistenceService;
    private final SeckillStockService stockService;
    private final SeckillMqMetrics metrics;
    private final SeckillMqConsumerProperties consumerBudget;
    private final SeckillClusterConsumeBudget clusterConsumeBudget;

    /**
     * {@code consumerBudget} 原先走 {@code @Autowired(required = false)} 的 setter 注入，
     * 违反仓库的构造器注入约定：容器要先构造再调 setter，中间那段时间对象持有的是默认预算，
     * 而 {@code prepareStart} 读的就是这个字段。改用与 {@code metrics} 同样的
     * {@link ObjectProvider}：可选依赖在**构造期**就地兜底，字段可以是 final。
     */
    @Autowired
    public SeckillOrderDeadLetterConsumer(
            SeckillOrderPersistenceService persistenceService,
            SeckillStockService stockService,
            ObjectProvider<SeckillMqMetrics> metricsProvider,
            ObjectProvider<SeckillMqConsumerProperties> consumerBudgetProvider,
            ObjectProvider<SeckillClusterConsumeBudget> clusterConsumeBudgetProvider) {
        this(persistenceService, stockService,
                metricsProvider.getIfAvailable(SeckillMqMetrics::noop),
                consumerBudgetProvider.getIfAvailable(SeckillMqConsumerProperties::defaults),
                clusterConsumeBudgetProvider.getIfAvailable(SeckillClusterConsumeBudget::disabled));
    }

    public SeckillOrderDeadLetterConsumer(
            SeckillOrderPersistenceService persistenceService,
            SeckillStockService stockService,
            SeckillMqMetrics metrics,
            SeckillMqConsumerProperties consumerBudget) {
        this(persistenceService, stockService, metrics, consumerBudget,
                SeckillClusterConsumeBudget.disabled());
    }

    public SeckillOrderDeadLetterConsumer(
            SeckillOrderPersistenceService persistenceService,
            SeckillStockService stockService,
            SeckillMqMetrics metrics,
            SeckillMqConsumerProperties consumerBudget,
            SeckillClusterConsumeBudget clusterConsumeBudget) {
        this.persistenceService = persistenceService;
        this.stockService = stockService;
        this.metrics = metrics;
        this.consumerBudget = consumerBudget == null
                ? SeckillMqConsumerProperties.defaults() : consumerBudget;
        this.clusterConsumeBudget = clusterConsumeBudget == null
                ? SeckillClusterConsumeBudget.disabled() : clusterConsumeBudget;
    }

    public SeckillOrderDeadLetterConsumer(
            SeckillOrderPersistenceService persistenceService,
            SeckillStockService stockService,
            SeckillMqMetrics metrics) {
        this(persistenceService, stockService, metrics, SeckillMqConsumerProperties.defaults());
    }

    public SeckillOrderDeadLetterConsumer(
            SeckillOrderPersistenceService persistenceService,
            SeckillStockService stockService) {
        this(persistenceService, stockService, SeckillMqMetrics.noop());
    }

    @Override
    public void onMessage(SeckillOrderMessage message) {
        Timer.Sample sample = metrics.startProcessing();
        try {
            processMessage(message);
        } finally {
            metrics.recordProcessingDuration(SeckillMqMetrics.Consumer.DLQ, sample);
        }
    }

    private void processMessage(SeckillOrderMessage message) {
        try {
            acquireClusterBudget();
            if (isPoisonMessage(message)) {
                log.error("丢弃非法秒杀死信，无法安全查询或补偿: messagePresent={}, "
                                + "seckillNoPresent={}, activityId={}, userId={}, quantity={}",
                        message != null,
                        message != null && message.getSeckillNo() != null && !message.getSeckillNo().isBlank(),
                        message == null ? null : message.getActivityId(),
                        message == null ? null : message.getUserId(),
                        message == null ? null : message.getQuantity());
                metrics.record(SeckillMqMetrics.Consumer.DLQ,
                        SeckillMqMetrics.Outcome.POISON_DISCARDED);
                return;
            }
            SeckillOrder order = persistenceService.findBySeckillNo(message.getSeckillNo());
            if (order != null) {
                if (!persistenceService.isCompleteMaterializedOrder(order)) {
                    metrics.record(SeckillMqMetrics.Consumer.DLQ, SeckillMqMetrics.Outcome.SKIPPED);
                    return;
                }
                if (!stockService.markSuccess(
                        order.getActivityId(),
                        order.getUserId(),
                        order.getSeckillNo(),
                        order.getQuantity(),
                        order.getOrderId(),
                        order.getOrderNo(),
                        order.getExpireTime())) {
                    throw new IllegalStateException(RESULT_UPDATE_FAILURE_MESSAGE);
                }
                metrics.record(SeckillMqMetrics.Consumer.DLQ, SeckillMqMetrics.Outcome.REPAIRED);
                return;
            }

            SeckillCompensationOutcome outcome = stockService.failAndRestore(
                    message.getActivityId(),
                    message.getUserId(),
                    message.getSeckillNo(),
                    message.getQuantity(),
                    RETRIES_EXHAUSTED_MESSAGE);
            metrics.recordCompensation(SeckillMqMetrics.Consumer.DLQ, outcome);
            if (outcome != SeckillCompensationOutcome.APPLIED
                    && outcome != SeckillCompensationOutcome.ALREADY_FAILED) {
                throw new IllegalStateException(COMPENSATION_STATE_FAILURE_MESSAGE + outcome);
            }
            metrics.record(SeckillMqMetrics.Consumer.DLQ, SeckillMqMetrics.Outcome.COMPENSATED);
        } catch (RuntimeException failure) {
            recordRetry();
            throw failure;
        }
    }

    private void acquireClusterBudget() {
        SeckillClusterConsumeBudget.Decision decision = clusterConsumeBudget.acquire();
        metrics.recordClusterBudget(SeckillMqMetrics.Consumer.DLQ,
                SeckillMqMetrics.ClusterBudgetOutcome.valueOf(decision.name()));
        if (decision == SeckillClusterConsumeBudget.Decision.REJECTED) {
            throw new IllegalStateException("秒杀 MQ 集群消费预算已耗尽");
        }
        if (decision == SeckillClusterConsumeBudget.Decision.UNAVAILABLE) {
            throw new IllegalStateException("秒杀 MQ 集群消费预算不可用");
        }
    }

    private void recordRetry() {
        metrics.recordProcessingFailure(SeckillMqMetrics.Consumer.DLQ);
        metrics.record(SeckillMqMetrics.Consumer.DLQ, SeckillMqMetrics.Outcome.RETRY);
    }

    /**
     * DLQ handling is deliberately smaller than the hot-path consumer so a
     * Redis/DB incident cannot turn compensation retries into another storm;
     * the optional shared budget also covers both consumers with one ceiling.
     */
    @Override
    public void prepareStart(DefaultMQPushConsumer consumer) {
        int threads = consumerBudget.dlqThreads();
        int prefetch = consumerBudget.dlqPrefetchMessages();
        consumer.setConsumeThreadMin(threads);
        consumer.setConsumeThreadMax(threads);
        consumer.setPullThresholdForQueue(prefetch);
        consumer.setPullThresholdForTopic(prefetch);
        consumer.setPullBatchSize(Math.min(MAX_PULL_BATCH_SIZE, prefetch));
        consumer.setConsumeMessageBatchMaxSize(1);
    }

    private static boolean isPoisonMessage(SeckillOrderMessage message) {
        return !SeckillOrderMessageIdentity.isValid(message);
    }
}
