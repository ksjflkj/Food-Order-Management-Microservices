package com.foodorder.notification.controller;

import com.foodorder.common.result.Result;
import com.foodorder.notification.dto.NotificationCreateDTO;
import com.foodorder.notification.service.NotificationService;
import com.foodorder.notification.vo.NotificationVO;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/internal/notifications")
public class InternalNotificationController {
    private final NotificationService notificationService;

    public InternalNotificationController(NotificationService notificationService) {
        this.notificationService = notificationService;
    }

    @PostMapping
    public Result<NotificationVO> create(@Valid @RequestBody NotificationCreateDTO dto) {
        return Result.success(notificationService.create(dto));
    }
}
