package com.foodorder.aichat.client;

import com.foodorder.aichat.client.dto.ActivityDTO;
import com.foodorder.aichat.client.dto.CouponDTO;
import com.foodorder.aichat.client.dto.PageResponseDTO;
import com.foodorder.aichat.client.dto.MerchantMarketingHealthDTO;
import com.foodorder.common.result.Result;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;

@FeignClient(name = "marketing-service", contextId = "chatMarketingContextClient")
public interface MarketingContextClient {
    @GetMapping("/internal/marketing/context/coupons")
    Result<PageResponseDTO<CouponDTO>> myCoupons(
            @RequestParam("actorId") Long userId,
            @RequestParam("status") String status,
            @RequestParam("current") Long current,
            @RequestParam("size") Long size
    );

    @GetMapping("/internal/marketing/context/activities")
    Result<List<ActivityDTO>> activeActivities(@RequestParam(value = "merchantId", required = false) Long merchantId);

    @GetMapping("/internal/marketing/assistant/merchants/health")
    Result<MerchantMarketingHealthDTO> merchantMarketingHealth(
            @RequestParam("actorId") Long actorId,
            @RequestParam(value = "merchantId", required = false) Long merchantId,
            @RequestParam(value = "issue", required = false) String issue,
            @RequestParam("limit") Integer limit
    );
}
