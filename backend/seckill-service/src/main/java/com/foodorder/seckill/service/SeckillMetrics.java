package com.foodorder.seckill.service;

public record SeckillMetrics(long reservationCount, long successCount, long failedCount) {
    public static final SeckillMetrics ZERO = new SeckillMetrics(0, 0, 0);
}
