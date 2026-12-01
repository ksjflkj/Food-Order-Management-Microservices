package com.foodorder.notification.sse;

/**
 * Redis Pub/Sub 频道名。通知写入实例把新通知 publish 到该频道，
 * 所有 notification-service 实例订阅后各自查本地连接表投递，解决「连接与写入不在同一实例」的问题。
 */
public final class SseChannels {
    public static final String NOTIFICATION_STREAM = "notification:stream";

    private SseChannels() {
    }
}
