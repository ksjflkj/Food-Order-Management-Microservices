package com.foodorder.order.service;

import com.foodorder.common.constant.OrderFulfillmentStatus;
import com.foodorder.common.exception.BusinessException;
import com.foodorder.common.result.OutcomeStatus;
import com.foodorder.common.result.Result;
import com.foodorder.order.client.PaymentClient;
import com.foodorder.order.client.dto.PaymentPayRequestDTO;
import com.foodorder.order.client.dto.PaymentPayResultDTO;
import com.foodorder.order.vo.OrderPaymentSnapshotVO;
import org.springframework.stereotype.Service;

@Service
public class OrderPaymentApplicationService {
    private static final String BALANCE_CHANNEL = "BALANCE";

    private final OrderService orderService;
    private final PaymentClient paymentClient;

    public OrderPaymentApplicationService(OrderService orderService, PaymentClient paymentClient) {
        this.orderService = orderService;
        this.paymentClient = paymentClient;
    }

    public void pay(Long userId, Long orderId) {
        OrderPaymentSnapshotVO snapshot = orderService.getPaymentSnapshot(userId, orderId);
        Result<PaymentPayResultDTO> result = paymentClient.pay(userId, paymentRequest(orderId, snapshot));
        PaymentPayResultDTO payment = result == null ? null : result.getData();
        if (result == null || result.getCode() != 200) {
            throw BusinessException.fromResult(result, "支付失败");
        }
        if (result.getOutcome() != null && result.getOutcome() != OutcomeStatus.SUCCESS) {
            throw BusinessException.fromResult(result, "支付结果暂时无法确认");
        }
        if (payment == null
                || !OrderFulfillmentStatus.PAID.equals(payment.getStatus())
                || payment.getPayNo() == null) {
            throw new BusinessException("支付未完成，请稍后重试");
        }

        // 支付服务确认资金成功后，本地立即闭环；异步支付通知仍作为跨服务补偿兜底。
        orderService.markPaidByPayment(userId, orderId, payment.getPayNo());
    }

    private PaymentPayRequestDTO paymentRequest(Long orderId, OrderPaymentSnapshotVO snapshot) {
        PaymentPayRequestDTO request = new PaymentPayRequestDTO();
        request.setOrderId(orderId);
        request.setChannel(BALANCE_CHANNEL);
        request.setOrderNo(snapshot.getOrderNo());
        request.setAmount(snapshot.getAmount());
        request.setOrderStatus(snapshot.getStatus());
        request.setExpireTime(snapshot.getExpireTime());
        return request;
    }
}
