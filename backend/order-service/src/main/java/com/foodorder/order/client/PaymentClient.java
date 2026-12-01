package com.foodorder.order.client;

import com.foodorder.common.constant.SecurityConstants;
import com.foodorder.common.result.Result;
import com.foodorder.order.client.dto.PaymentPayRequestDTO;
import com.foodorder.order.client.dto.PaymentPayResultDTO;
import com.foodorder.order.client.dto.PaymentRefundRequestDTO;
import com.foodorder.order.client.dto.PaymentRefundResultDTO;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import com.foodorder.order.client.dto.PaymentRefundSourceDTO;
import com.foodorder.order.client.dto.PaymentPartialRefundRequestDTO;

@FeignClient(name = "payment-service", fallbackFactory = PaymentClientFallbackFactory.class)
public interface PaymentClient {
    @GetMapping("/internal/payments/refunds-v2/source/{orderId}")
    Result<PaymentRefundSourceDTO> refundSource(@RequestHeader(SecurityConstants.USER_ID_HEADER) Long userId,
            @PathVariable("orderId") Long orderId);

    @PostMapping("/internal/payments/refunds-v2")
    Result<PaymentRefundResultDTO> refundPartial(@RequestHeader(SecurityConstants.USER_ID_HEADER) Long userId,
            @RequestBody PaymentPartialRefundRequestDTO dto);

    @GetMapping("/internal/payments/refunds-v2/{requestNo}")
    Result<PaymentRefundResultDTO> queryPartialRefund(@RequestHeader(SecurityConstants.USER_ID_HEADER) Long userId,
            @PathVariable("requestNo") String requestNo);
    @PostMapping("/internal/payments/pay")
    Result<PaymentPayResultDTO> pay(
            @RequestHeader(SecurityConstants.USER_ID_HEADER) Long userId,
            @RequestBody PaymentPayRequestDTO dto
    );

    @PostMapping("/internal/payments/refund")
    Result<PaymentRefundResultDTO> refund(@RequestBody PaymentRefundRequestDTO dto);
}
