package com.foodorder.aichat.client;

import com.foodorder.aichat.client.dto.UserDishDTO;
import com.foodorder.aichat.client.dto.MerchantCatalogHealthDTO;
import com.foodorder.common.result.Result;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;

@FeignClient(name = "product-service", contextId = "chatProductContextClient")
public interface ProductContextClient {
    @GetMapping("/internal/product/context/merchants/{merchantId}/dishes")
    Result<List<UserDishDTO>> merchantDishes(@PathVariable("merchantId") Long merchantId);

    @GetMapping("/internal/product/assistant/merchants/catalog-health")
    Result<MerchantCatalogHealthDTO> merchantCatalogHealth(
            @RequestParam("actorId") Long actorId,
            @RequestParam(value = "merchantId", required = false) Long merchantId,
            @RequestParam(value = "issue", required = false) String issue,
            @RequestParam("limit") Integer limit
    );
}
