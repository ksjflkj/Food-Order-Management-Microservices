package com.foodorder.marketing.client;

import com.foodorder.common.client.OwnerMerchantPageSupport;
import com.foodorder.common.result.Result;
import com.foodorder.marketing.client.dto.MerchantSummaryDTO;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;

@FeignClient(name = "merchant-service", contextId = "marketingMerchantInternalClient")
public interface MerchantInternalClient {
    @GetMapping("/internal/merchant/{merchantId}/owner")
    Result<Boolean> isOwner(@PathVariable("merchantId") Long merchantId, @RequestParam("userId") Long userId);

    @GetMapping("/internal/merchant/owner/{userId}/active-ids/page")
    Result<List<Long>> listActiveMerchantIdsPage(
            @PathVariable("userId") Long userId,
            @RequestParam("afterId") Long afterId,
            @RequestParam("limit") Integer limit
    );

    default Result<List<Long>> listActiveMerchantIds(Long userId) {
        return OwnerMerchantPageSupport.collect(
                (afterId, limit) -> listActiveMerchantIdsPage(userId, afterId, limit)
        );
    }

    @GetMapping("/internal/merchant/summaries")
    Result<List<MerchantSummaryDTO>> summaries(@RequestParam("ids") List<Long> ids);
}
