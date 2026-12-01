package com.foodorder.merchant.client;

import com.foodorder.common.result.Result;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;

@FeignClient(name = "auth-user-service")
public interface UserInternalClient {
    @GetMapping("/internal/user/count")
    Result<Long> count();

    @PostMapping("/internal/user/{id}/promote-merchant")
    Result<String> promoteToMerchant(@PathVariable("id") Long userId);
}
