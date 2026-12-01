package com.foodorder.merchant.client;

import com.foodorder.common.result.Result;
import com.foodorder.merchant.client.dto.PopularDishSnapshotDTO;
import java.util.List;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

@FeignClient(name = "product-service")
public interface ProductInternalClient {
    @GetMapping("/internal/product/dishes")
    Result<List<PopularDishSnapshotDTO>> dishes(@RequestParam("ids") List<Long> ids);

    @GetMapping("/internal/product/dish-count")
    Result<Long> dishCount();
}
