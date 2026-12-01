package com.foodorder.seckill.exception;

import com.foodorder.common.exception.BusinessException;

public final class SeckillOrderMessageValidationException extends BusinessException {
    public SeckillOrderMessageValidationException() {
        super("秒杀订单消息不完整");
    }
}
