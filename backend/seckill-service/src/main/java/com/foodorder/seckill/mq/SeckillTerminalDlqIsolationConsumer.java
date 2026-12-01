package com.foodorder.seckill.mq;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.foodorder.seckill.entity.SeckillDlqIsolationMessage;
import com.foodorder.seckill.mapper.SeckillDlqIsolationMessageMapper;
import lombok.extern.slf4j.Slf4j;
import org.apache.rocketmq.common.message.MessageConst;
import org.apache.rocketmq.common.message.MessageExt;
import org.apache.rocketmq.spring.annotation.RocketMQMessageListener;
import org.apache.rocketmq.spring.core.RocketMQListener;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;

@Component
@Slf4j
@RocketMQMessageListener(
        topic = "%DLQ%${foodorder.seckill.dlq-consumer-group:seckill-dlq-consumer}",
        consumerGroup = "${foodorder.seckill.dlq-isolation-consumer-group:seckill-dlq-isolation}",
        consumeThreadNumber = 1,
        consumeThreadMax = 1,
        maxReconsumeTimes = 16
)
public class SeckillTerminalDlqIsolationConsumer implements RocketMQListener<MessageExt> {
    public static final String STATUS_PENDING = "PENDING";
    public static final String STATUS_QUARANTINED = "QUARANTINED";

    private final SeckillDlqIsolationMessageMapper mapper;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public SeckillTerminalDlqIsolationConsumer(
            SeckillDlqIsolationMessageMapper mapper,
            ObjectMapper objectMapper,
            Clock clock) {
        this.mapper = mapper;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    @Override
    public void onMessage(MessageExt rawMessage) {
        if (rawMessage == null || rawMessage.getMsgId() == null
                || rawMessage.getMsgId().isBlank()) {
            throw new IllegalArgumentException("二级死信缺少 Broker 消息 ID");
        }
        SeckillOrderMessage payload = decode(rawMessage.getBody());
        boolean replayedMessage = rawMessage.getProperty(
                SeckillDlqReplayProducer.REPLAY_SOURCE_ID) != null;
        boolean replayable = !replayedMessage && SeckillOrderMessageIdentity.isValid(payload);
        LocalDateTime now = LocalDateTime.now(clock);

        SeckillDlqIsolationMessage isolated = new SeckillDlqIsolationMessage();
        isolated.setBrokerMessageId(rawMessage.getMsgId());
        isolated.setOriginMessageId(firstNonBlank(
                rawMessage.getProperty(MessageConst.PROPERTY_DLQ_ORIGIN_MESSAGE_ID),
                rawMessage.getProperty(MessageConst.PROPERTY_ORIGIN_MESSAGE_ID)));
        isolated.setOriginTopic(firstNonBlank(
                rawMessage.getProperty(MessageConst.PROPERTY_DLQ_ORIGIN_TOPIC),
                // Classic retries retain the business topic in RETRY_TOPIC;
                // REAL_TOPIC can be the broker's delayed retry destination.
                firstNonBlank(rawMessage.getProperty(MessageConst.PROPERTY_RETRY_TOPIC),
                        rawMessage.getProperty(MessageConst.PROPERTY_REAL_TOPIC))));
        isolated.setSeckillNo(replayable ? payload.getSeckillNo() : null);
        isolated.setActivityId(replayable ? payload.getActivityId() : null);
        isolated.setBrokerName(rawMessage.getBrokerName());
        isolated.setQueueId(rawMessage.getQueueId());
        isolated.setQueueOffset(rawMessage.getQueueOffset());
        isolated.setReconsumeTimes(rawMessage.getReconsumeTimes());
        isolated.setPayload(rawMessage.getBody());
        isolated.setStatus(replayable ? STATUS_PENDING : STATUS_QUARANTINED);
        isolated.setReplayBatchId(rawMessage.getProperty(
                SeckillDlqReplayProducer.REPLAY_BATCH_ID));
        isolated.setReplayError(replayedMessage
                ? "回放消息再次进入二级 DLQ，禁止自动递归回放"
                : null);
        isolated.setStoreTime(toLocalDateTime(rawMessage.getStoreTimestamp(), now));
        isolated.setCreateTime(now);
        isolated.setUpdateTime(now);

        int inserted = mapper.insertIfAbsent(isolated);
        if (!replayable && inserted > 0) {
            log.error("已隔离无法安全回放的秒杀二级死信: brokerMessageId={}, queueOffset={}",
                    rawMessage.getMsgId(), rawMessage.getQueueOffset());
        }
    }

    private SeckillOrderMessage decode(byte[] body) {
        if (body == null || body.length == 0) return null;
        try {
            return objectMapper.readValue(body, SeckillOrderMessage.class);
        } catch (RuntimeException | java.io.IOException ignored) {
            return null;
        }
    }

    private LocalDateTime toLocalDateTime(long timestamp, LocalDateTime fallback) {
        if (timestamp <= 0) return fallback;
        return LocalDateTime.ofInstant(Instant.ofEpochMilli(timestamp), clock.getZone());
    }

    private static String firstNonBlank(String first, String second) {
        if (first != null && !first.isBlank()) return first;
        return second == null || second.isBlank() ? null : second;
    }
}
