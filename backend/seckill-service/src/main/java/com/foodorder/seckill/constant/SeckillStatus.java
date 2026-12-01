package com.foodorder.seckill.constant;

/**
 * 秒杀相关状态常量集中管理，避免魔法字符串散落。
 */
public final class SeckillStatus {
    // 活动状态
    public static final String ACTIVITY_DRAFT = "DRAFT";
    public static final String ACTIVITY_PENDING_REVIEW = "PENDING_REVIEW";
    public static final String ACTIVITY_REJECTED = "REJECTED";
    public static final String ACTIVITY_APPROVED = "APPROVED";
    public static final String ACTIVITY_READY = "READY";
    public static final String ACTIVITY_RUNNING = "RUNNING";
    public static final String ACTIVITY_ENDED = "ENDED";
    public static final String ACTIVITY_CANCELLED = "CANCELLED";
    public static final String ACTIVITY_TERMINATED = "TERMINATED";

    // 秒杀单状态
    public static final String ORDER_CREATED = "CREATED";
    public static final String ORDER_CANCELLED = "CANCELLED";

    // 预扣结果 → 前端轮询用的排队状态
    public static final String RESULT_QUEUING = "QUEUING";
    public static final String RESULT_SUCCESS = "SUCCESS";
    public static final String RESULT_FAILED = "FAILED";
    public static final String RESULT_CANCELLED = "CANCELLED";

    private SeckillStatus() {
    }
}
