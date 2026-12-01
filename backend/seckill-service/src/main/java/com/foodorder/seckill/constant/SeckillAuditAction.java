package com.foodorder.seckill.constant;

/**
 * 秒杀活动审计动作。
 */
public final class SeckillAuditAction {
    public static final String CREATE = "CREATE";
    public static final String UPDATE = "UPDATE";
    public static final String SUBMIT = "SUBMIT";
    public static final String WITHDRAW = "WITHDRAW";
    public static final String APPROVE = "APPROVE";
    public static final String REJECT = "REJECT";
    public static final String CANCEL = "CANCEL";
    public static final String WARMUP_SUCCESS = "WARMUP_SUCCESS";
    public static final String WARMUP_FAILED = "WARMUP_FAILED";
    public static final String START = "START";
    public static final String END = "END";
    public static final String TERMINATE = "TERMINATE";

    private SeckillAuditAction() {
    }
}
