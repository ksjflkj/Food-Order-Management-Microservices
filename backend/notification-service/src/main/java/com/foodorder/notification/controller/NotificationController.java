package com.foodorder.notification.controller;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.foodorder.common.constant.SecurityConstants;
import com.foodorder.common.exception.BusinessException;
import com.foodorder.common.result.Result;
import com.foodorder.notification.dto.NotificationQueryDTO;
import com.foodorder.notification.service.NotificationService;
import com.foodorder.notification.vo.NotificationVO;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/notifications")
public class NotificationController {
    private final NotificationService notificationService;

    public NotificationController(NotificationService notificationService) {
        this.notificationService = notificationService;
    }

    @GetMapping
    public Result<Page<NotificationVO>> list(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false) String role,
            @ModelAttribute NotificationQueryDTO query
    ) {
        Receiver receiver = resolveReceiver(userId, role);
        return Result.success(notificationService.pageReceiverNotifications(receiver.type(), receiver.id(), query));
    }

    @GetMapping("/unread-count")
    public Result<Long> unreadCount(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false) String role
    ) {
        Receiver receiver = resolveReceiver(userId, role);
        return Result.success(notificationService.unreadCount(receiver.type(), receiver.id()));
    }

    @PostMapping("/{id}/read")
    public Result<String> markRead(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false) String role,
            @PathVariable Long id
    ) {
        Receiver receiver = resolveReceiver(userId, role);
        notificationService.markRead(receiver.type(), receiver.id(), id);
        return Result.successMessage("已读成功");
    }

    @PostMapping("/read-all")
    public Result<Integer> markAllRead(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false) String role
    ) {
        Receiver receiver = resolveReceiver(userId, role);
        return Result.success(notificationService.markAllRead(receiver.type(), receiver.id()));
    }

    @DeleteMapping("/read")
    public Result<Integer> deleteAllRead(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false) String role
    ) {
        Receiver receiver = resolveReceiver(userId, role);
        return Result.success(notificationService.deleteAllRead(receiver.type(), receiver.id()));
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
