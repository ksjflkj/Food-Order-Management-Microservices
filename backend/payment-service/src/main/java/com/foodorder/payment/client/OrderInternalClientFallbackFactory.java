package com.foodorder.payment.client;

import com.foodorder.common.exception.BusinessException;
import com.foodorder.common.result.OutcomeStatus;
import com.foodorder.common.result.Result;
import com.foodorder.payment.client.dto.OrderPaymentSnapshotDTO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cloud.openfeign.FallbackFactory;
import org.springframework.stereotype.Component;

@Component
@Slf4j
public class OrderInternalClientFallbackFactory implements FallbackFactory<OrderInternalClient> {

    @Override
    public OrderInternalClient create(Throwable cause) {
        log.warn("order-service internal client unavailable: type={}, message={}",
                cause == null ? "unknown" : cause.getClass().getName(),
                cause == null ? "unknown" : cause.getMessage());
        return new OrderInternalClient() {
            @Override public Result<com.foodorder.payment.client.dto.AfterSaleRefundFactDTO> afterSaleRefundFact(Long id,Long userId,String afterSaleNo) {
                throw unavailable();
            }
            @Override
            public Result<String> markAfterSaleRefunded(Long id, Long userId,
                    com.foodorder.payment.client.dto.AfterSaleRefundCallbackDTO dto) {
                throw unavailable();
            }
            @Override
            public Result<OrderPaymentSnapshotDTO> paymentSnapshot(Long id, Long userId) {
                throw unavailable();
            }

            @Override
            public Result<String> markPaid(Long id, Long userId, String payNo) {
                throw unavailable();
            }

            @Override
            public Result<String> markRefunded(Long id, Long userId, String refundNo) {
                throw unavailable();
            }
        };
    }

    private BusinessException unavailable() {
        return new BusinessException(503, "订单服务暂时不可用，请稍后重试", OutcomeStatus.UNKNOWN);
    }
}
