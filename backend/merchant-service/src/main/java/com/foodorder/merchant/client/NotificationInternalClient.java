package com.foodorder.merchant.client;

import com.foodorder.common.result.Result;
import com.foodorder.merchant.client.dto.NotificationCreateDTO;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

@FeignClient(name = "notification-service", contextId = "merchantNotificationInternalClient")
public interface NotificationInternalClient {
    @PostMapping("/internal/notifications")
    Result<Object> create(@RequestBody NotificationCreateDTO dto);
}
