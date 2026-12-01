package com.foodorder.notification.controller;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.foodorder.common.constant.SecurityConstants;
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

import static com.foodorder.common.security.RequestIdentity.requireAdmin;

@RestController
@RequestMapping("/api/admin/notifications")
public class AdminNotificationController {
    private final NotificationService notificationService;

    public AdminNotificationController(NotificationService notificationService) {
        this.notificationService = notificationService;
    }

    @GetMapping
    public Result<Page<NotificationVO>> list(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false) String role,
            @ModelAttribute NotificationQueryDTO query
    ) {
        requireAdmin(userId, role);
        return Result.success(notificationService.pageAdminNotifications(query));
    }

    @GetMapping("/unread-count")
    public Result<Long> unreadCount(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false) String role
    ) {
        requireAdmin(userId, role);
        return Result.success(notificationService.unreadAdminCount());
    }

    @PostMapping("/{id}/read")
    public Result<String> markRead(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false) String role,
            @PathVariable Long id
    ) {
        requireAdmin(userId, role);
        notificationService.markRead(id);
        return Result.successMessage("已读成功");
    }

    @PostMapping("/read-all")
    public Result<Integer> markAllRead(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false) String role
    ) {
        requireAdmin(userId, role);
        return Result.success(notificationService.markAllAdminRead());
    }

    @DeleteMapping("/read")
    public Result<Integer> deleteAllRead(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false) String role
    ) {
        requireAdmin(userId, role);
        return Result.success(notificationService.deleteAllAdminRead());
    }
}
