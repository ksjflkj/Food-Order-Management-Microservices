package com.foodorder.seckill.mq;

import com.foodorder.seckill.service.SeckillReservationResult;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public final class SeckillTransactionContext {
    private final SeckillOrderMessage message;
    private SeckillReservationResult reservationResult = new SeckillReservationResult(
            SeckillReservationResult.Status.UNKNOWN,
            null,
            null);

    public SeckillTransactionContext(SeckillOrderMessage message) {
        this.message = message;
    }

}
