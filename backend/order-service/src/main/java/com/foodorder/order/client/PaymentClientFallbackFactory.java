package com.foodorder.order.client;

import com.foodorder.common.exception.BusinessException;
import com.foodorder.common.result.OutcomeStatus;
import com.foodorder.order.client.dto.PaymentPayRequestDTO;
import com.foodorder.order.client.dto.PaymentPayResultDTO;
import com.foodorder.order.client.dto.PaymentRefundRequestDTO;
import com.foodorder.order.client.dto.PaymentRefundResultDTO;
import com.foodorder.common.result.Result;
import org.springframework.cloud.openfeign.FallbackFactory;
import org.springframework.stereotype.Component;

@Component
public class PaymentClientFallbackFactory implements FallbackFactory<PaymentClient> {
    @Override
    public PaymentClient create(Throwable cause) {
        return new PaymentClient() {
            @Override public Result<com.foodorder.order.client.dto.PaymentRefundSourceDTO> refundSource(Long userId, Long orderId) {
                throw unavailable(cause);
            }
            @Override public Result<PaymentRefundResultDTO> refundPartial(Long userId,
                    com.foodorder.order.client.dto.PaymentPartialRefundRequestDTO dto) {
                throw unavailable(cause);
            }
            @Override public Result<PaymentRefundResultDTO> queryPartialRefund(Long userId, String requestNo) {
                throw unavailable(cause);
            }
            @Override
            public Result<PaymentPayResultDTO> pay(Long userId, PaymentPayRequestDTO dto) {
                throw unavailable(cause);
            }

            @Override
            public Result<PaymentRefundResultDTO> refund(PaymentRefundRequestDTO dto) {
                throw unavailable(cause);
            }
        };
    }

    private BusinessException unavailable(Throwable cause) {
        return new BusinessException(503, "支付服务暂时不可用，请稍后重试", OutcomeStatus.UNKNOWN);
    }
}
