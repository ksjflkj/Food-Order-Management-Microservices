package com.foodorder.seckill.client;

import com.foodorder.common.result.Result;
import com.foodorder.seckill.client.dto.OrderSeckillMaterializationDTO;
import com.foodorder.seckill.client.dto.OrderSeckillMaterializeRequestDTO;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

@FeignClient(name = "order-service", contextId = "seckillOrderInternalClient")
public interface OrderInternalClient {
    @PostMapping("/internal/order/seckill-materializations")
    Result<OrderSeckillMaterializationDTO> materialize(
            @RequestBody OrderSeckillMaterializeRequestDTO request);

    @GetMapping("/internal/order/seckill-materializations/{seckillNo}")
    Result<OrderSeckillMaterializationDTO> getBySeckillNo(
            @PathVariable("seckillNo") String seckillNo);
}
