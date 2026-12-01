package com.foodorder.aichat.client;

import com.foodorder.aichat.client.dto.UserDishDTO;
import com.foodorder.common.result.Result;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;

@FeignClient(name = "product-service", contextId = "assistantProductClient")
public interface ProductAssistantClient {
    @GetMapping("/internal/product/assistant/dishes")
    Result<List<UserDishDTO>> search(
            @RequestParam(value = "keyword", required = false) String keyword,
            @RequestParam(value = "merchantId", required = false) Long merchantId,
            @RequestParam(value = "categoryId", required = false) Long categoryId,
            @RequestParam("limit") Integer limit
    );

    @GetMapping("/internal/product/assistant/dishes/{dishId}")
    Result<UserDishDTO> detail(@PathVariable("dishId") Long dishId);
}
