package com.foodorder.order.client;

import com.foodorder.common.result.Result;
import com.foodorder.order.client.dto.SeckillOrderReleaseRequestDTO;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

@FeignClient(name = "seckill-service", contextId = "orderSeckillInternalClient")
public interface SeckillInternalClient {
    @PostMapping("/internal/seckill/orders/{seckillNo}/release")
    Result<String> releaseOrder(
            @PathVariable("seckillNo") String seckillNo,
            @RequestBody SeckillOrderReleaseRequestDTO request);
}
