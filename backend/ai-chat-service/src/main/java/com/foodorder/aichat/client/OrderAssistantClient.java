package com.foodorder.aichat.client;

import com.foodorder.aichat.client.dto.AssistantCartItemDTO;
import com.foodorder.aichat.client.dto.AssistantOrderDetailDTO;
import com.foodorder.aichat.client.dto.AssistantOrderSummaryDTO;
import com.foodorder.common.result.Result;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;

@FeignClient(name = "order-service", contextId = "assistantOrderReadClient")
public interface OrderAssistantClient {
    @GetMapping("/internal/order/assistant/users/{userId}/orders")
    Result<List<AssistantOrderSummaryDTO>> orders(
            @PathVariable("userId") Long userId,
            @RequestParam(value = "status", required = false) String status,
            @RequestParam("limit") Integer limit
    );

    @GetMapping("/internal/order/assistant/users/{userId}/orders/{orderId}")
    Result<AssistantOrderDetailDTO> orderDetail(
            @PathVariable("userId") Long userId,
            @PathVariable("orderId") Long orderId
    );

    @GetMapping("/internal/order/assistant/users/{userId}/cart")
    Result<List<AssistantCartItemDTO>> cart(@PathVariable("userId") Long userId);
}
