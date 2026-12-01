package com.foodorder.review.client;

import com.foodorder.common.result.Result;
import com.foodorder.review.client.dto.UserSummaryDTO;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;

@FeignClient(name = "auth-user-service")
public interface UserInternalClient {
    @GetMapping("/internal/user/{id}/summary")
    Result<UserSummaryDTO> summary(@PathVariable("id") Long id);

    @GetMapping("/internal/user/summaries")
    Result<List<UserSummaryDTO>> summaries(@RequestParam("ids") List<Long> ids);
}
