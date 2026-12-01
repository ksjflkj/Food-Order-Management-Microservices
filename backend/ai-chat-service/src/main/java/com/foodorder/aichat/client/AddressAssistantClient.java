package com.foodorder.aichat.client;

import com.foodorder.aichat.client.dto.AssistantAddressDTO;
import com.foodorder.common.result.Result;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

import java.util.List;

@FeignClient(name = "auth-user-service", contextId = "assistantAddressClient")
public interface AddressAssistantClient {
    @GetMapping("/internal/user/assistant/{userId}/addresses")
    Result<List<AssistantAddressDTO>> addresses(@PathVariable("userId") Long userId);
}
