package com.foodorder.seckill.constant;

/**
 * 秒杀相关的 Redis key 集中管理，避免散落拼错。
 */
public final class SeckillRedisKeys {
    private SeckillRedisKeys() {
    }

    private static String tag(Long activityId) {
        return "seckill:{" + activityId + "}:";
    }

    public static String activityKey(Long activityId) {
        return tag(activityId) + "activity";
    }

    public static String stockKey(Long activityId) {
        return tag(activityId) + "stock";
    }

    public static String buyersKey(Long activityId) {
        return tag(activityId) + "buyers";
    }

    public static String resultKey(Long activityId, String seckillNo) {
        return tag(activityId) + "result:" + seckillNo;
    }

    public static String metricsKey(Long activityId) {
        return tag(activityId) + "metrics";
    }

    public static String cancellationCountsKey(Long activityId) {
        return tag(activityId) + "cancellation-counts";
    }

    public static String cancellationCooldownKey(Long activityId, Long userId) {
        return tag(activityId) + "cancellation-cooldown:" + userId;
    }

    public static String blockedBuyersKey(Long activityId) {
        return tag(activityId) + "blocked-buyers";
    }

    public static String releaseMarkerKey(Long activityId, String seckillNo) {
        return tag(activityId) + "release:" + seckillNo;
    }
}
