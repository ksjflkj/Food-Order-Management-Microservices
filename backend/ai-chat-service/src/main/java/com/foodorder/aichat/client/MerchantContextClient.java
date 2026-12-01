package com.foodorder.aichat.client;

import com.foodorder.aichat.client.dto.AdminDashboardDTO;
import com.foodorder.aichat.client.dto.MerchantStatisticsDTO;
import com.foodorder.aichat.client.dto.MerchantAssistantSettlementSummaryDTO;
import com.foodorder.aichat.client.dto.MerchantAssistantStoreDTO;
import com.foodorder.common.client.OwnerMerchantPageSupport;
import com.foodorder.common.result.Result;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;

@FeignClient(name = "merchant-service", contextId = "chatMerchantContextClient")
public interface MerchantContextClient {
    @GetMapping("/internal/merchant/context/statistics")
    Result<MerchantStatisticsDTO> merchantStatistics(@RequestParam("actorId") Long userId);

    @GetMapping("/internal/merchant/context/admin-dashboard")
    Result<AdminDashboardDTO> adminDashboard(
            @RequestParam("actorId") Long userId,
            @RequestParam("actorRole") String role
    );

    // 由 userId 在服务端解析其名下门店ID，供商家上下文忽略客户端传入的 merchantId、避免越权。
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

    @GetMapping("/internal/merchant/assistant/owners/{actorId}/stores/page")
    Result<List<MerchantAssistantStoreDTO>> assistantStoresPage(
            @PathVariable("actorId") Long actorId,
            @RequestParam("afterId") Long afterId,
            @RequestParam("limit") Integer limit
    );

    default Result<List<MerchantAssistantStoreDTO>> assistantStores(Long actorId) {
        return OwnerMerchantPageSupport.collectItems(
                (afterId, limit) -> assistantStoresPage(actorId, afterId, limit),
                store -> store == null || store.merchantId() == null ? -1L : store.merchantId()
        );
    }

    @GetMapping("/internal/merchant/assistant/owners/{actorId}/settlement-summary")
    Result<MerchantAssistantSettlementSummaryDTO> assistantSettlementSummary(
            @PathVariable("actorId") Long actorId,
            @RequestParam(value = "merchantId", required = false) Long merchantId,
            @RequestParam("days") Integer days,
            @RequestParam("recentLimit") Integer recentLimit
    );
}
