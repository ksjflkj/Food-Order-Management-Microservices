package com.foodorder.product.client;

import com.foodorder.common.client.OwnerMerchantPageSupport;
import com.foodorder.common.result.Result;
import com.foodorder.product.vo.MerchantOptionVO;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;

@FeignClient(name = "merchant-service")
public interface MerchantInternalClient {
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

    @GetMapping("/internal/merchant/owner/{userId}/active/page")
    Result<List<MerchantOptionVO>> listActiveMerchantsPage(
            @PathVariable("userId") Long userId,
            @RequestParam("afterId") Long afterId,
            @RequestParam("limit") Integer limit
    );

    default Result<List<MerchantOptionVO>> listActiveMerchants(Long userId) {
        return OwnerMerchantPageSupport.collectItems(
                (afterId, limit) -> listActiveMerchantsPage(userId, afterId, limit),
                option -> option.getId() == null ? -1L : option.getId()
        );
    }
}
