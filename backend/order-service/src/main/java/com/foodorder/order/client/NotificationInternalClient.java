package com.foodorder.order.client;

import com.foodorder.common.result.Result;
import com.foodorder.order.client.dto.NotificationCreateDTO;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

@FeignClient(name = "notification-service", contextId = "orderNotificationInternalClient")
public interface NotificationInternalClient {
    @PostMapping("/internal/notifications")
    Result<Object> create(@RequestBody NotificationCreateDTO dto);
}
