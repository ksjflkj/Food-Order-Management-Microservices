package com.foodorder.review.client;

import com.foodorder.common.client.OwnerMerchantPageSupport;
import com.foodorder.common.result.Result;
import com.foodorder.review.client.dto.MerchantRatingUpdateDTO;
import com.foodorder.review.client.dto.MerchantSummaryDTO;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;

@FeignClient(name = "merchant-service")
public interface MerchantInternalClient {
    @GetMapping("/internal/merchant/owner/{userId}/active-ids/page")
    Result<List<Long>> activeMerchantIdsPage(
            @PathVariable("userId") Long userId,
            @RequestParam("afterId") Long afterId,
            @RequestParam("limit") Integer limit
    );

    default Result<List<Long>> activeMerchantIds(Long userId) {
        return OwnerMerchantPageSupport.collect(
                (afterId, limit) -> activeMerchantIdsPage(userId, afterId, limit)
        );
    }

    @GetMapping("/internal/merchant/{merchantId}/summary")
    Result<MerchantSummaryDTO> summary(@PathVariable("merchantId") Long merchantId);

    @GetMapping("/internal/merchant/summaries")
    Result<List<MerchantSummaryDTO>> summaries(@RequestParam("ids") List<Long> ids);

    @GetMapping("/internal/merchant/ids-by-name")
    Result<List<Long>> idsByShopName(@RequestParam("shopName") String shopName);

    @GetMapping("/internal/merchant/{merchantId}/owner")
    Result<Boolean> owner(@PathVariable("merchantId") Long merchantId, @RequestParam("userId") Long userId);

    @PostMapping("/internal/merchant/{merchantId}/rating")
    Result<String> updateRating(@PathVariable("merchantId") Long merchantId, @RequestBody MerchantRatingUpdateDTO dto);
}
