package com.foodorder.payment.client;

import com.foodorder.common.result.Result;
import com.foodorder.payment.client.dto.OrderPaymentSnapshotDTO;
import com.foodorder.payment.client.dto.AfterSaleRefundCallbackDTO;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

@FeignClient(name = "order-service", fallbackFactory = OrderInternalClientFallbackFactory.class)
public interface OrderInternalClient {
    @GetMapping("/internal/order/{id}/after-sales/{afterSaleNo}/refund-fact")
    Result<com.foodorder.payment.client.dto.AfterSaleRefundFactDTO> afterSaleRefundFact(@PathVariable("id") Long id,
            @RequestParam("userId") Long userId,@PathVariable("afterSaleNo") String afterSaleNo);
    @PostMapping("/internal/order/{id}/after-sales/refunded")
    Result<String> markAfterSaleRefunded(@PathVariable("id") Long id,
            @RequestParam("userId") Long userId, @RequestBody AfterSaleRefundCallbackDTO dto);
    @GetMapping("/internal/order/{id}/payment-snapshot")
    Result<OrderPaymentSnapshotDTO> paymentSnapshot(
            @PathVariable("id") Long id,
            @RequestParam("userId") Long userId
    );

    @PostMapping("/internal/order/{id}/paid")
    Result<String> markPaid(
            @PathVariable("id") Long id,
            @RequestParam("userId") Long userId,
            @RequestParam("payNo") String payNo
    );

    @PostMapping("/internal/order/{id}/refunded")
    Result<String> markRefunded(
            @PathVariable("id") Long id,
            @RequestParam("userId") Long userId,
            @RequestParam("refundNo") String refundNo
    );
}
