package com.foodorder.notification.sse;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * 周期性向所有 SSE 连接发送心跳注释帧，兼两个作用：
 * 1) 维持长连接存活，穿透中间代理/防火墙的空闲超时；
 * 2) 借发送探测顺带清理已断开的连接（send 失败即摘除）。
 */
@Component
public class SseHeartbeatTask {
    private final SseConnectionRegistry registry;

    public SseHeartbeatTask(SseConnectionRegistry registry) {
        this.registry = registry;
    }

    @Scheduled(fixedRateString = "#{@environment.getProperty('notification.sse.heartbeat-interval', "
            + "T(java.time.Duration), T(java.time.Duration).ofSeconds(30)).toMillis()}")
    public void heartbeat() {
        SseEmitter.SseEventBuilder ping = SseEmitter.event().comment("ping");
        registry.broadcastHeartbeat(ping);
    }
}
