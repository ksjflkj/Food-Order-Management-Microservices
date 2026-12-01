package com.foodorder.order.client;

import com.foodorder.common.client.OwnerMerchantPageSupport;
import com.foodorder.common.result.Result;
import com.foodorder.order.client.dto.MerchantSummaryDTO;
import com.foodorder.order.client.dto.BusinessEligibilityDTO;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;
import java.math.BigDecimal;

@FeignClient(name = "merchant-service", contextId = "orderMerchantInternalClient")
public interface MerchantInternalClient {
    @GetMapping("/internal/merchant/chat/pickup-evidence")
    Result<com.foodorder.order.client.dto.PickupChatEvidenceDTO> pickupEvidence(
            @RequestParam("actorId") Long actorId,@RequestParam("actorType") String actorType,
            @RequestParam("orderId") Long orderId,@RequestParam("merchantId") Long merchantId,
            @RequestParam("customerId") Long customerId,@RequestParam("conversationId") Long conversationId,
            @RequestParam(value="messageId",required=false) Long messageId);
    @GetMapping("/internal/merchant/{merchantId}/contact")
    Result<com.foodorder.order.client.dto.MerchantContactDTO> contact(@PathVariable("merchantId") Long merchantId);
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

    @GetMapping("/internal/merchant/{merchantId}/summary")
    Result<MerchantSummaryDTO> getMerchantSummary(@PathVariable("merchantId") Long merchantId);

    @GetMapping("/internal/merchant/summaries")
    Result<List<MerchantSummaryDTO>> listMerchantSummaries(@RequestParam("ids") List<Long> ids);

    @GetMapping("/internal/merchant/{merchantId}/business-eligibility")
    Result<BusinessEligibilityDTO> businessEligibility(
            @PathVariable("merchantId") Long merchantId,
            @RequestParam("mode") String mode,
            @RequestParam(value = "areaCode", required = false) String areaCode,
            @RequestParam("goodsAmount") BigDecimal goodsAmount
    );
}
