package com.foodorder.order.client;

import com.foodorder.common.result.Result;
import com.foodorder.order.client.dto.ProductDishSnapshotDTO;
import com.foodorder.order.client.dto.ProductStockBatchRequestDTO;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;

@FeignClient(name = "product-service")
public interface ProductInternalClient {
    @PostMapping("/internal/product/stock/restore-partial")
    Result<String> restorePartialStock(@RequestBody com.foodorder.order.client.dto.ProductPartialStockRestoreDTO dto);

    @GetMapping("/internal/product/dishes")
    Result<List<ProductDishSnapshotDTO>> listDishes(@RequestParam("ids") List<Long> ids);

    @PostMapping("/internal/product/stock/deduct")
    Result<String> deductStock(
            @RequestParam("orderId") Long orderId,
            @RequestParam("dishId") Long dishId,
            @RequestParam("quantity") Integer quantity
    );

    @PostMapping("/internal/product/stock/restore")
    Result<String> restoreStock(
            @RequestParam("orderId") Long orderId,
            @RequestParam("dishId") Long dishId,
            @RequestParam("quantity") Integer quantity
    );

    /** Atomic multi-dish command; legacy single-dish endpoints remain above. */
    @PostMapping("/internal/product/stock/deduct-batch")
    Result<String> deductStockBatch(@RequestBody ProductStockBatchRequestDTO request);

    /** Atomic multi-dish restore command; legacy single-dish endpoint remains above. */
    @PostMapping("/internal/product/stock/restore-batch")
    Result<String> restoreStockBatch(@RequestBody ProductStockBatchRequestDTO request);
}
