package com.foodorder.seckill.mq;

import com.foodorder.common.exception.BusinessException;
import com.foodorder.seckill.config.SeckillProperties;
import com.foodorder.seckill.constant.SeckillStatus;
import com.foodorder.seckill.dto.SeckillActivitySnapshot;
import com.foodorder.seckill.service.SeckillActivityCacheService;
import com.foodorder.seckill.service.SeckillReservationResult;
import com.foodorder.seckill.service.SeckillStockService;
import com.foodorder.seckill.support.SeckillNoCodec;
import org.apache.rocketmq.spring.annotation.RocketMQTransactionListener;
import org.apache.rocketmq.spring.core.RocketMQLocalTransactionListener;
import org.apache.rocketmq.spring.core.RocketMQLocalTransactionState;
import org.apache.rocketmq.spring.support.RocketMQHeaders;
import org.springframework.messaging.Message;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.LocalDateTime;

@Component
@RocketMQTransactionListener
public class SeckillOrderTransactionListener implements RocketMQLocalTransactionListener {
    private final SeckillActivityCacheService activityCacheService;
    private final SeckillStockService stockService;
    private final SeckillNoCodec seckillNoCodec;
    private final SeckillProperties properties;

    public SeckillOrderTransactionListener(
            SeckillActivityCacheService activityCacheService,
            SeckillStockService stockService,
            SeckillNoCodec seckillNoCodec,
            SeckillProperties properties) {
        this.activityCacheService = activityCacheService;
        this.stockService = stockService;
        this.seckillNoCodec = seckillNoCodec;
        this.properties = properties;
    }

    @Override
    public RocketMQLocalTransactionState executeLocalTransaction(Message message, Object contextValue) {
        if (!(contextValue instanceof SeckillTransactionContext context)) {
            return RocketMQLocalTransactionState.UNKNOWN;
        }

        try {
            SeckillOrderMessage orderMessage = context.getMessage();
            SeckillActivitySnapshot snapshot = activityCacheService.find(orderMessage.getActivityId());
            if (snapshot == null) {
                context.setReservationResult(notWarmed());
                return RocketMQLocalTransactionState.ROLLBACK;
            }

            Duration buyersTtl = Duration.between(LocalDateTime.now(), snapshot.endTime())
                    .plus(properties.resultTtl());
            if (buyersTtl.isZero() || buyersTtl.isNegative()) {
                context.setReservationResult(notWarmed());
                return RocketMQLocalTransactionState.ROLLBACK;
            }

            SeckillReservationResult reservationResult = stockService.reserve(
                    orderMessage.getActivityId(),
                    orderMessage.getUserId(),
                    orderMessage.getSeckillNo(),
                    orderMessage.getQuantity(),
                    buyersTtl);
            context.setReservationResult(reservationResult);
            return switch (reservationResult.status()) {
                case OK -> RocketMQLocalTransactionState.COMMIT;
                case ALREADY, NOT_WARMED, NOT_RUNNING, OUT_OF_STOCK,
                        COOLDOWN, RETRY_LIMIT -> RocketMQLocalTransactionState.ROLLBACK;
                case UNKNOWN -> RocketMQLocalTransactionState.UNKNOWN;
            };
        } catch (RuntimeException ex) {
            return RocketMQLocalTransactionState.UNKNOWN;
        }
    }

    @Override
    public RocketMQLocalTransactionState checkLocalTransaction(Message message) {
        Object key = message.getHeaders().get(RocketMQHeaders.PREFIX + RocketMQHeaders.KEYS);
        if (key == null || String.valueOf(key).isBlank()) {
            return RocketMQLocalTransactionState.ROLLBACK;
        }
        String seckillNo = String.valueOf(key);

        Long activityId;
        try {
            activityId = seckillNoCodec.parseActivityId(seckillNo);
        } catch (BusinessException ex) {
            return RocketMQLocalTransactionState.ROLLBACK;
        }

        try {
            String resultStatus = stockService.findResultStatus(activityId, seckillNo);
            if (SeckillStatus.RESULT_QUEUING.equals(resultStatus)
                    || SeckillStatus.RESULT_SUCCESS.equals(resultStatus)) {
                return RocketMQLocalTransactionState.COMMIT;
            }
            if (resultStatus == null || SeckillStatus.RESULT_FAILED.equals(resultStatus)) {
                return RocketMQLocalTransactionState.ROLLBACK;
            }
            if (SeckillStatus.RESULT_CANCELLED.equals(resultStatus)) {
                return RocketMQLocalTransactionState.ROLLBACK;
            }
            return RocketMQLocalTransactionState.UNKNOWN;
        } catch (RuntimeException ex) {
            return RocketMQLocalTransactionState.UNKNOWN;
        }
    }

    private static SeckillReservationResult notWarmed() {
        return new SeckillReservationResult(
                SeckillReservationResult.Status.NOT_WARMED,
                null,
                null);
    }
}
