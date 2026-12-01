package com.foodorder.payment.controller;

import com.foodorder.common.constant.SecurityConstants;
import com.foodorder.common.result.OutcomeStatus;
import com.foodorder.common.result.Result;
import com.foodorder.payment.dto.PaymentPartialRefundDTO;
import com.foodorder.payment.service.impl.PaymentPartialRefundService;
import com.foodorder.payment.vo.PaymentRefundVO;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import static com.foodorder.common.security.RequestIdentity.requireUserId;

@RestController
@RequestMapping("/internal/payments/refunds-v2")
public class InternalPartialRefundController {
    private final PaymentPartialRefundService service;
    public InternalPartialRefundController(PaymentPartialRefundService service) { this.service = service; }

    @PostMapping
    public Result<PaymentRefundVO> refund(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @Valid @RequestBody PaymentPartialRefundDTO dto) {
        return result(service.refund(requireUserId(userId), dto));
    }

    @GetMapping("/{requestNo}")
    public Result<PaymentRefundVO> query(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @PathVariable String requestNo) {
        return result(service.query(requireUserId(userId), requestNo));
    }

    @GetMapping("/source/{orderId}")
    public Result<com.foodorder.payment.vo.PaymentRefundSourceVO> source(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @PathVariable Long orderId) {
        return Result.success(service.source(requireUserId(userId), orderId));
    }

    private Result<PaymentRefundVO> result(PaymentRefundVO refund) {
        return Result.success(refund).withOutcome(refund != null && "REFUNDED".equals(refund.getStatus())
                ? OutcomeStatus.SUCCESS : OutcomeStatus.UNKNOWN);
    }
}
