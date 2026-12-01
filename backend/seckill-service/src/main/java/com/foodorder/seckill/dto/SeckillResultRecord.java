package com.foodorder.seckill.dto;

import java.time.LocalDateTime;

public record SeckillResultRecord(
        String seckillNo,
        Long activityId,
        Long userId,
        String status,
        String message,
        Long orderId,
        String orderNo,
        LocalDateTime expireTime) {

    public SeckillResultRecord(
            String seckillNo,
            Long activityId,
            Long userId,
            String status,
            String message) {
        this(seckillNo, activityId, userId, status, message, null, null, null);
    }
}
