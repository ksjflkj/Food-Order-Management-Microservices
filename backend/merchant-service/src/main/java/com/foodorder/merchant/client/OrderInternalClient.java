package com.foodorder.merchant.client;

import com.foodorder.common.result.Result;
import com.foodorder.merchant.client.dto.OrderAdminStatisticsDTO;
import com.foodorder.merchant.client.dto.OrderMerchantStatisticsDTO;
import com.foodorder.merchant.client.dto.PopularDishSalesDTO;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;

@FeignClient(name = "order-service")
public interface OrderInternalClient {
    @GetMapping("/internal/order/popular-dishes")
    Result<PopularDishSalesDTO> popularDishes();

    @GetMapping("/internal/order/{id}/chat-context")
    Result<com.foodorder.merchant.client.dto.MerchantChatOrderDTO> chatContext(@PathVariable("id") Long orderId,
            @RequestParam("userId") Long userId, @RequestParam("merchantId") Long merchantId);
    @GetMapping("/internal/order/admin-statistics")
    Result<OrderAdminStatisticsDTO> adminStatistics();

    @PostMapping("/internal/order/merchant-statistics")
    Result<OrderMerchantStatisticsDTO> merchantStatistics(@RequestBody List<Long> merchantIds);

    @PostMapping("/internal/order/{id}/settlement-release-authorization")
    Result<Boolean> authorizeSettlementRelease(@PathVariable("id") Long orderId,
            @RequestParam("merchantId") Long merchantId, @RequestParam("ruleVersion") String ruleVersion);
}
