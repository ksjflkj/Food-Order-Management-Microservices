package com.foodorder.seckill.mq;

import com.foodorder.seckill.config.SeckillProperties;
import org.apache.rocketmq.client.producer.SendResult;
import org.apache.rocketmq.client.producer.SendStatus;
import org.apache.rocketmq.spring.core.RocketMQTemplate;
import org.apache.rocketmq.spring.support.RocketMQHeaders;
import org.springframework.messaging.MessagingException;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.stereotype.Component;

@Component
public class SeckillDlqReplayProducer {
    public static final String REPLAY_SOURCE_ID = "foodorder-seckill-dlq-replay-source-id";
    public static final String REPLAY_BATCH_ID = "foodorder-seckill-dlq-replay-batch-id";

    private final RocketMQTemplate rocketMQTemplate;
    private final SeckillProperties properties;

    public SeckillDlqReplayProducer(
            RocketMQTemplate rocketMQTemplate,
            SeckillProperties properties) {
        this.rocketMQTemplate = rocketMQTemplate;
        this.properties = properties;
    }

    public void send(
            Long isolationMessageId,
            String batchId,
            SeckillOrderMessage payload) {
        SendResult result = rocketMQTemplate.syncSend(
                properties.topic(),
                MessageBuilder.withPayload(payload)
                        .setHeader(RocketMQHeaders.KEYS, payload.getSeckillNo())
                        .setHeader(REPLAY_SOURCE_ID, String.valueOf(isolationMessageId))
                        .setHeader(REPLAY_BATCH_ID, batchId)
                        .build());
        if (result == null || result.getSendStatus() != SendStatus.SEND_OK) {
            throw new MessagingException("秒杀二级死信回放发送失败");
        }
    }
}
