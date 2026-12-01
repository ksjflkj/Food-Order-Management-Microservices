package com.foodorder.payment.controller;

import com.foodorder.common.constant.SecurityConstants;
import com.foodorder.common.result.Result;
import com.foodorder.common.result.OutcomeStatus;
import com.foodorder.payment.dto.PaymentPayDTO;
import com.foodorder.payment.service.PaymentService;
import com.foodorder.payment.vo.PaymentPayVO;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import static com.foodorder.common.security.RequestIdentity.requireUserId;

@RestController
@RequestMapping("/api/payments")
public class PaymentController {
    private final PaymentService paymentService;

    public PaymentController(PaymentService paymentService) {
        this.paymentService = paymentService;
    }

    @PostMapping("/pay")
    public Result<PaymentPayVO> pay(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @Valid @RequestBody PaymentPayDTO dto
    ) {
        var payment = paymentService.pay(requireUserId(userId), dto);
        return Result.success(payment).withOutcome(
                "PAID".equals(payment == null ? null : payment.getStatus())
                        ? OutcomeStatus.SUCCESS
                        : OutcomeStatus.UNKNOWN
        );
    }

}
