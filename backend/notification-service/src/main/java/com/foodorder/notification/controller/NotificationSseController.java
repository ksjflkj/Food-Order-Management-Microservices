package com.foodorder.notification.controller;

import com.foodorder.common.constant.SecurityConstants;
import com.foodorder.common.exception.BusinessException;
import com.foodorder.notification.config.NotificationSseProperties;
import com.foodorder.notification.service.NotificationService;
import com.foodorder.notification.sse.SseConnectionRegistry;
import com.foodorder.notification.sse.SseEventType;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * 通知实时推送端点。浏览器 EventSource 建立长连接后，本实例把该连接登记到 registry，
 * 由 Redis 订阅侧在收到广播时推送匹配事件。鉴权沿用网关注入的 X-User-Id/X-Role，
 * 与其余 REST 接口一致——各角色只能订到属于自己的通知。
 */
@RestController
@RequestMapping("/api/notifications")
@Slf4j
public class NotificationSseController {
    private final SseConnectionRegistry registry;
    private final NotificationService notificationService;
    private final NotificationSseProperties sseProperties;

    /** Kept for focused controller tests that do not load configuration properties. */
    public NotificationSseController(SseConnectionRegistry registry, NotificationService notificationService) {
        this(registry, notificationService, new NotificationSseProperties());
    }

    @Autowired
    public NotificationSseController(
            SseConnectionRegistry registry,
            NotificationService notificationService,
            NotificationSseProperties sseProperties
    ) {
        sseProperties.validate();
        this.registry = registry;
        this.notificationService = notificationService;
        this.sseProperties = sseProperties;
    }

    @GetMapping("/stream")
    public SseEmitter stream(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false) String role
    ) {
        log.info("[sse-stream] connection request, headerUserId={}, headerRole={}", userId, role);
        Receiver receiver = resolveReceiver(userId, role);
        // This is the absolute async request lifetime; heartbeats separately keep
        // intermediaries from applying a shorter idle timeout.
        SseEmitter emitter = new SseEmitter(sseProperties.getTimeout().toMillis());
        // 额外传登录 userId 供限额使用：ADMIN 的 receiver.id() 恒为 null（共用投递桶），
        // 只按 receiver 限额会把全体管理员算作同一个人。
        // 超限时 register 抛 429，此处不返回 emitter，异步请求不会开始。
        registry.register(receiver.type(), receiver.id(), userId, emitter);
        log.info("[sse-stream] registered receiver={}:{}", receiver.type(), receiver.id());
        sendInitialUnreadCount(emitter, receiver);
        return emitter;
    }

    // 连接建立后立即推一次当前未读数，让前端无需再发一次轮询即可对齐角标。
    // 与实时通知/心跳共用 registry 队列，保证同一 emitter 不会并发 send。
    private void sendInitialUnreadCount(SseEmitter emitter, Receiver receiver) {
        try {
            long unread = notificationService.unreadCount(receiver.type(), receiver.id());
            if (!registry.enqueue(emitter, SseEmitter.event().name(SseEventType.UNREAD_COUNT).data(unread))) {
                log.debug("Initial unread count was not accepted, receiver={}:{}", receiver.type(), receiver.id());
            }
        } catch (RuntimeException ex) {
            log.warn("[sse-stream] initial unread count unavailable, receiverType={}, failureType={}",
                    receiver.type(), ex.getClass().getSimpleName());
        }
    }

    private Receiver resolveReceiver(Long userId, String role) {
        if (userId == null) {
            throw new BusinessException(401, "请先登录");
        }
        if ("ADMIN".equals(role)) {
            return new Receiver("ADMIN", null);
        }
        if ("MERCHANT".equals(role)) {
            return new Receiver("MERCHANT", userId);
        }
        if ("USER".equals(role)) {
            return new Receiver("USER", userId);
        }
        throw new BusinessException("无权操作");
    }

    private record Receiver(String type, Long id) {
    }
}
