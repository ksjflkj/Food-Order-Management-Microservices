package com.foodorder.payment.service;

import com.foodorder.payment.dto.PaymentPayDTO;
import com.foodorder.payment.dto.InternalPaymentPayDTO;
import com.foodorder.payment.dto.PaymentRefundDTO;
import com.foodorder.payment.vo.PaymentPayVO;
import com.foodorder.payment.vo.PaymentRefundVO;

import java.time.LocalDateTime;

public interface PaymentService {
    PaymentPayVO pay(Long userId, PaymentPayDTO dto);

    PaymentPayVO payFromOrder(Long userId, InternalPaymentPayDTO dto);

    PaymentRefundVO refund(PaymentRefundDTO dto);

    int closeTimeoutPayments(LocalDateTime now);

    int compensateNotifications(int batchSize);

    int retryRefunds(int batchSize);

    int retryReversals(int batchSize);
}
