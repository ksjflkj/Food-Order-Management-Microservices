package com.foodorder.notification.sse;

/**
 * SSE 事件名。前端 EventSource 按事件名注册监听器，故发布端与订阅端必须共用同一套常量。
 */
public final class SseEventType {
    /** 一条新通知，data 为 NotificationVO 的 JSON。 */
    public static final String NOTIFICATION = "notification";
    /** 未读数变化，data 为最新未读数（整数）。连接建立时会先推一次当前未读数。 */
    public static final String UNREAD_COUNT = "unread-count";

    private SseEventType() {
    }
}
