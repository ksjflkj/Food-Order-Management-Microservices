package com.foodorder.seckill.mq;

import com.foodorder.seckill.config.SeckillMqConsumerProperties;
import com.foodorder.seckill.config.SeckillMqRetryBudget;
import com.foodorder.seckill.config.SeckillProperties;
import com.foodorder.seckill.exception.SeckillDbStockMismatchException;
import com.foodorder.seckill.exception.SeckillOrderMessageValidationException;
import com.foodorder.seckill.entity.SeckillOrder;
import com.foodorder.seckill.service.SeckillCompensationOutcome;
import com.foodorder.seckill.service.SeckillOrderPersistenceService;
import com.foodorder.seckill.service.SeckillStockService;
import com.foodorder.seckill.metrics.SeckillMqMetrics;
import com.google.common.util.concurrent.RateLimiter;
import io.micrometer.core.instrument.Timer;
import lombok.extern.slf4j.Slf4j;
import org.apache.rocketmq.client.consumer.DefaultMQPushConsumer;
import org.apache.rocketmq.spring.annotation.RocketMQMessageListener;
import org.apache.rocketmq.spring.core.RocketMQListener;
import org.apache.rocketmq.spring.core.RocketMQPushConsumerLifecycleListener;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Component;

@Component
@RocketMQMessageListener(
        topic = "${foodorder.seckill.topic:seckill-order-topic}",
        consumerGroup = "${foodorder.seckill.consumer-group:seckill-consumer}",
        consumeThreadNumber = SeckillMqConsumerProperties.DEFAULT_MAIN_THREADS,
        consumeThreadMax = SeckillMqConsumerProperties.DEFAULT_MAIN_THREADS,
        maxReconsumeTimes = SeckillMqRetryBudget.MAIN_MAX_RECONSUME_TIMES
)
@Slf4j
public class SeckillOrderConsumer implements RocketMQListener<SeckillOrderMessage>,
        RocketMQPushConsumerLifecycleListener {
    private static final String COMPENSATION_STATE_FAILURE_MESSAGE = "秒杀失败补偿状态异常: ";
    private static final String UNIDENTIFIABLE_MESSAGE_WARNING =
            "Rejected unidentifiable seckill order message after validation failure";
    private static final int MAX_PULL_BATCH_SIZE = 16;

    private final SeckillOrderPersistenceService persistenceService;
    private final SeckillStockService stockService;
    private final RateLimiter rateLimiter;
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
    public SeckillOrderConsumer(
            SeckillOrderPersistenceService persistenceService,
            SeckillStockService stockService,
            SeckillProperties properties,
            ObjectProvider<SeckillMqMetrics> metricsProvider,
            ObjectProvider<SeckillMqConsumerProperties> consumerBudgetProvider,
            ObjectProvider<SeckillClusterConsumeBudget> clusterConsumeBudgetProvider) {
        this(persistenceService, stockService, properties,
                metricsProvider.getIfAvailable(SeckillMqMetrics::noop),
                consumerBudgetProvider.getIfAvailable(SeckillMqConsumerProperties::defaults),
                clusterConsumeBudgetProvider.getIfAvailable(SeckillClusterConsumeBudget::disabled));
    }

    public SeckillOrderConsumer(
            SeckillOrderPersistenceService persistenceService,
            SeckillStockService stockService,
            SeckillProperties properties,
            SeckillMqMetrics metrics,
            SeckillMqConsumerProperties consumerBudget) {
        this(persistenceService, stockService, properties, metrics, consumerBudget,
                SeckillClusterConsumeBudget.disabled());
    }

    public SeckillOrderConsumer(
            SeckillOrderPersistenceService persistenceService,
            SeckillStockService stockService,
            SeckillProperties properties,
            SeckillMqMetrics metrics,
            SeckillMqConsumerProperties consumerBudget,
            SeckillClusterConsumeBudget clusterConsumeBudget) {
        this.persistenceService = persistenceService;
        this.stockService = stockService;
        this.rateLimiter = RateLimiter.create(properties.consumePermitsPerSecond());
        this.metrics = metrics;
        this.consumerBudget = consumerBudget == null
                ? SeckillMqConsumerProperties.defaults() : consumerBudget;
        this.clusterConsumeBudget = clusterConsumeBudget == null
                ? SeckillClusterConsumeBudget.disabled() : clusterConsumeBudget;
    }

    public SeckillOrderConsumer(
            SeckillOrderPersistenceService persistenceService,
            SeckillStockService stockService,
            SeckillProperties properties,
            SeckillMqMetrics metrics) {
        this(persistenceService, stockService, properties, metrics,
                SeckillMqConsumerProperties.defaults());
    }

    public SeckillOrderConsumer(
            SeckillOrderPersistenceService persistenceService,
            SeckillStockService stockService,
            SeckillProperties properties) {
        this(persistenceService, stockService, properties, SeckillMqMetrics.noop());
    }

    @Override
    public void onMessage(SeckillOrderMessage message) {
        Timer.Sample sample = metrics.startProcessing();
        try {
            processMessage(message);
        } finally {
            metrics.recordProcessingDuration(SeckillMqMetrics.Consumer.MAIN, sample);
        }
    }

    private void processMessage(SeckillOrderMessage message) {
        rateLimiter.acquire();

        try {
            acquireClusterBudget();
            if (SeckillOrderMessageIdentity.isValid(message)
                    && com.foodorder.seckill.constant.SeckillStatus.RESULT_FAILED.equals(
                            stockService.findResultStatus(
                                    message.getActivityId(), message.getSeckillNo()))) {
                metrics.record(SeckillMqMetrics.Consumer.MAIN, SeckillMqMetrics.Outcome.SKIPPED);
                return;
            }
            persistenceService.persistOrder(message);
            repairIfComplete(message.getSeckillNo());
            metrics.record(SeckillMqMetrics.Consumer.MAIN, SeckillMqMetrics.Outcome.PROCESSED);
        } catch (SeckillOrderMessageValidationException ex) {
            if (!SeckillOrderMessageIdentity.isValid(message)) {
                log.warn(UNIDENTIFIABLE_MESSAGE_WARNING);
                metrics.record(SeckillMqMetrics.Consumer.MAIN,
                        SeckillMqMetrics.Outcome.POISON_DISCARDED);
                return;
            }
            compensateAndRecord(message, ex.getMessage());
            return;
        } catch (SeckillDbStockMismatchException ex) {
            RepairOutcome repairOutcome = repairIfPresent(message.getSeckillNo());
            if (repairOutcome != RepairOutcome.NOT_FOUND) {
                metrics.record(SeckillMqMetrics.Consumer.MAIN,
                        repairOutcome == RepairOutcome.REPAIRED
                                ? SeckillMqMetrics.Outcome.REPAIRED
                                : SeckillMqMetrics.Outcome.SKIPPED);
                return;
            }
            compensateWithoutRestoringStockAndRecord(message, ex.getMessage());
            return;
        } catch (DuplicateKeyException ex) {
            RepairOutcome repairOutcome = repairIfPresent(message.getSeckillNo());
            if (repairOutcome != RepairOutcome.NOT_FOUND) {
                metrics.record(SeckillMqMetrics.Consumer.MAIN,
                        repairOutcome == RepairOutcome.REPAIRED
                                ? SeckillMqMetrics.Outcome.REPAIRED
                                : SeckillMqMetrics.Outcome.SKIPPED);
                return;
            }
            recordRetry();
            throw ex;
        } catch (RuntimeException ex) {
            recordRetry();
            throw ex;
        }
    }

    private void acquireClusterBudget() {
        SeckillClusterConsumeBudget.Decision decision = clusterConsumeBudget.acquire();
        metrics.recordClusterBudget(SeckillMqMetrics.Consumer.MAIN,
                SeckillMqMetrics.ClusterBudgetOutcome.valueOf(decision.name()));
        if (decision == SeckillClusterConsumeBudget.Decision.REJECTED) {
            throw new IllegalStateException("秒杀 MQ 集群消费预算已耗尽");
        }
        if (decision == SeckillClusterConsumeBudget.Decision.UNAVAILABLE) {
            throw new IllegalStateException("秒杀 MQ 集群消费预算不可用");
        }
    }

    /**
     * Keep broker-side prefetch and the local worker pool within the DB-backed
     * consumer budget. These are per-instance limits; the optional Redis-backed
     * shared budget provides the cluster-wide ceiling when explicitly enabled.
     */
    @Override
    public void prepareStart(DefaultMQPushConsumer consumer) {
        int threads = consumerBudget.mainThreads();
        int prefetch = consumerBudget.mainPrefetchMessages();
        consumer.setConsumeThreadMin(threads);
        consumer.setConsumeThreadMax(threads);
        consumer.setPullThresholdForQueue(prefetch);
        consumer.setPullThresholdForTopic(prefetch);
        consumer.setPullBatchSize(Math.min(MAX_PULL_BATCH_SIZE, prefetch));
        consumer.setConsumeMessageBatchMaxSize(1);
    }

    private RepairOutcome repairIfPresent(String seckillNo) {
        try {
            SeckillOrder order = persistenceService.findBySeckillNo(seckillNo);
            if (order == null) return RepairOutcome.NOT_FOUND;
            if (!persistenceService.isCompleteMaterializedOrder(order)) {
                return RepairOutcome.INCOMPLETE;
            }
            repairCompleteOrder(order);
            return RepairOutcome.REPAIRED;
        } catch (RuntimeException failure) {
            recordRetry();
            throw failure;
        }
    }

    private void repairIfComplete(String seckillNo) {
        SeckillOrder order = persistenceService.findBySeckillNo(seckillNo);
        if (order != null) repairIfComplete(order);
    }

    private void repairIfComplete(SeckillOrder order) {
        if (!persistenceService.isCompleteMaterializedOrder(order)) return;
        repairCompleteOrder(order);
    }

    private void repairCompleteOrder(SeckillOrder order) {
        if (!stockService.markSuccess(
                order.getActivityId(), order.getUserId(), order.getSeckillNo(),
                order.getQuantity(), order.getOrderId(), order.getOrderNo(),
                order.getExpireTime())) {
            throw new IllegalStateException("秒杀结果状态更新失败");
        }
    }

    /** 消息本身不可用（DB 未扣减）：预扣白占了一份从未落库的库存，归还。 */
    private SeckillCompensationOutcome compensate(SeckillOrderMessage message, String reason) {
        SeckillCompensationOutcome outcome = stockService.failAndRestore(
                message.getActivityId(),
                message.getUserId(),
                message.getSeckillNo(),
                message.getQuantity(),
                reason);
        metrics.recordCompensation(SeckillMqMetrics.Consumer.MAIN, outcome);
        requireTerminal(outcome);
        return outcome;
    }

    /**
     * DB 兜底扣减被拒：不归还预扣。DB 侧本来就没扣成功，归还会让 Redis 多出一份
     * DB 不承认的可售量，后续买家被放行到 DB 再失败、每次失败又归还，漂移自我放大。
     */
    private SeckillCompensationOutcome compensateWithoutRestoringStock(
            SeckillOrderMessage message,
            String reason
    ) {
        SeckillCompensationOutcome outcome = stockService.failWithoutRestoringStock(
                message.getActivityId(),
                message.getUserId(),
                message.getSeckillNo(),
                message.getQuantity(),
                reason);
        metrics.recordCompensation(SeckillMqMetrics.Consumer.MAIN, outcome);
        requireTerminal(outcome);
        return outcome;
    }

    private void compensateAndRecord(SeckillOrderMessage message, String reason) {
        try {
            compensate(message, reason);
            metrics.record(SeckillMqMetrics.Consumer.MAIN, SeckillMqMetrics.Outcome.COMPENSATED);
        } catch (RuntimeException failure) {
            recordRetry();
            throw failure;
        }
    }

    private void compensateWithoutRestoringStockAndRecord(
            SeckillOrderMessage message,
            String reason
    ) {
        try {
            compensateWithoutRestoringStock(message, reason);
            metrics.record(SeckillMqMetrics.Consumer.MAIN, SeckillMqMetrics.Outcome.COMPENSATED);
        } catch (RuntimeException failure) {
            recordRetry();
            throw failure;
        }
    }

    private void recordRetry() {
        metrics.recordProcessingFailure(SeckillMqMetrics.Consumer.MAIN);
        metrics.record(SeckillMqMetrics.Consumer.MAIN, SeckillMqMetrics.Outcome.RETRY);
    }

    private static void requireTerminal(SeckillCompensationOutcome outcome) {
        if (outcome != SeckillCompensationOutcome.APPLIED
                && outcome != SeckillCompensationOutcome.ALREADY_FAILED) {
            throw new IllegalStateException(COMPENSATION_STATE_FAILURE_MESSAGE + outcome);
        }
    }

    private enum RepairOutcome {
        NOT_FOUND,
        INCOMPLETE,
        REPAIRED
    }
}
