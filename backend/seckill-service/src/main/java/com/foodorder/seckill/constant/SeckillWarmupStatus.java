package com.foodorder.seckill.constant;

/**
 * 秒杀活动库存预热状态。
 */
public final class SeckillWarmupStatus {
    public static final String PENDING = "PENDING";
    public static final String SUCCESS = "SUCCESS";
    public static final String FAILED = "FAILED";
    public static final String MANUAL_REQUIRED = "MANUAL_REQUIRED";

    private SeckillWarmupStatus() {
    }
}
