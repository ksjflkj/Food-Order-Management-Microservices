package com.foodorder.seckill.exception;

import com.foodorder.common.exception.BusinessException;

public class SeckillDbStockMismatchException extends BusinessException {
    public SeckillDbStockMismatchException(Long activityId, Integer quantity) {
        super("秒杀数据库库存不足或活动不存在");
    }
}
