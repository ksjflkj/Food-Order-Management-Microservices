package com.foodorder.payment.controller;

import com.foodorder.common.constant.SecurityConstants;
import com.foodorder.common.result.Result;
import com.foodorder.common.result.OutcomeStatus;
import com.foodorder.payment.dto.InternalPaymentPayDTO;
import com.foodorder.payment.dto.PaymentRefundDTO;
import com.foodorder.payment.service.PaymentService;
import com.foodorder.payment.vo.PaymentPayVO;
import com.foodorder.payment.vo.PaymentRefundVO;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import static com.foodorder.common.security.RequestIdentity.requireUserId;

@RestController
@RequestMapping("/internal/payments")
public class InternalPaymentController {
    private final PaymentService paymentService;

    public InternalPaymentController(PaymentService paymentService) {
        this.paymentService = paymentService;
    }

    @PostMapping("/pay")
    public Result<PaymentPayVO> pay(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @Valid @RequestBody InternalPaymentPayDTO dto
    ) {
        PaymentPayVO payment = paymentService.payFromOrder(requireUserId(userId), dto);
        return Result.success(payment).withOutcome(
                "PAID".equals(payment == null ? null : payment.getStatus())
                        ? OutcomeStatus.SUCCESS
                        : OutcomeStatus.UNKNOWN
        );
    }

    @PostMapping("/refund")
    public Result<PaymentRefundVO> refund(@Valid @RequestBody PaymentRefundDTO dto) {
        PaymentRefundVO refund = paymentService.refund(dto);
        return Result.success(refund).withOutcome(
                "REFUNDED".equals(refund == null ? null : refund.getStatus())
                        ? OutcomeStatus.SUCCESS
                        : OutcomeStatus.UNKNOWN
        );
    }

}
