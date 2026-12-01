package com.foodorder.seckill.mq;

import com.foodorder.seckill.service.SeckillReservationResult;
import org.apache.rocketmq.client.producer.LocalTransactionState;

public record SeckillTransactionSendResult(
        LocalTransactionState localTransactionState,
        SeckillReservationResult reservationResult) {
}
