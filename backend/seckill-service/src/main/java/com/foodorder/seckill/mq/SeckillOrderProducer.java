package com.foodorder.seckill.mq;

import com.foodorder.seckill.config.SeckillProperties;
import org.apache.rocketmq.client.producer.SendStatus;
import org.apache.rocketmq.client.producer.TransactionSendResult;
import org.apache.rocketmq.spring.core.RocketMQTemplate;
import org.apache.rocketmq.spring.support.RocketMQHeaders;
import org.springframework.messaging.MessagingException;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.stereotype.Component;

@Component
public class SeckillOrderProducer {
    private final RocketMQTemplate rocketMQTemplate;
    private final SeckillProperties properties;

    public SeckillOrderProducer(RocketMQTemplate rocketMQTemplate, SeckillProperties properties) {
        this.rocketMQTemplate = rocketMQTemplate;
        this.properties = properties;
    }

    public SeckillTransactionSendResult sendOrderMessage(SeckillOrderMessage message) {
        SeckillTransactionContext context = new SeckillTransactionContext(message);
        TransactionSendResult result = rocketMQTemplate.sendMessageInTransaction(
                properties.topic(),
                MessageBuilder.withPayload(message)
                        .setHeader(RocketMQHeaders.KEYS, message.getSeckillNo())
                        .build(),
                context);
        if (result == null || result.getSendStatus() != SendStatus.SEND_OK) {
            throw new MessagingException("秒杀事务半消息发送失败");
        }
        return new SeckillTransactionSendResult(
                result.getLocalTransactionState(),
                context.getReservationResult());
    }
}
