package com.foodorder.order.client;

import com.foodorder.common.result.Result;
import com.foodorder.order.client.dto.UserSummaryDTO;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;

@FeignClient(name = "auth-user-service", contextId = "orderUserInternalClient")
public interface UserInternalClient {
    @GetMapping("/internal/user/summaries")
    Result<List<UserSummaryDTO>> summaries(@RequestParam("ids") List<Long> ids);
}
