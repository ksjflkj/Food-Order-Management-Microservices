package com.foodorder.review.client;

import com.foodorder.common.result.Result;
import com.foodorder.review.client.dto.OrderReviewableDTO;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;

@FeignClient(name = "order-service")
public interface OrderInternalClient {
    @GetMapping("/internal/order/{id}/reviewable")
    Result<OrderReviewableDTO> reviewable(@PathVariable("id") Long id, @RequestParam("userId") Long userId);

    @GetMapping("/internal/order/ids")
    Result<List<Long>> idsByOrderNo(@RequestParam("orderNo") String orderNo);
}
