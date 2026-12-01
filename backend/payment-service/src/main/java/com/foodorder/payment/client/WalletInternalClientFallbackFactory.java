package com.foodorder.payment.client;

import com.foodorder.common.exception.BusinessException;
import com.foodorder.common.result.OutcomeStatus;
import com.foodorder.common.result.Result;
import com.foodorder.payment.client.dto.WalletPayRequestDTO;
import com.foodorder.payment.client.dto.WalletRefundRequestDTO;
import com.foodorder.payment.client.dto.WalletTransactionDTO;
import org.springframework.cloud.openfeign.FallbackFactory;
import org.springframework.stereotype.Component;

@Component
public class WalletInternalClientFallbackFactory implements FallbackFactory<WalletInternalClient> {
    @Override
    public WalletInternalClient create(Throwable cause) {
        return new WalletInternalClient() {
            @Override public Result<com.foodorder.payment.client.dto.WalletRefundOriginFactDTO> refundOrigin(String requestNo) { throw unavailable(); }
            @Override
            public Result<WalletTransactionDTO> pay(WalletPayRequestDTO dto) {
                throw unavailable();
            }

            @Override
            public Result<WalletTransactionDTO> refund(WalletRefundRequestDTO dto) {
                throw unavailable();
            }

            @Override
            public Result<WalletTransactionDTO> findTransaction(String requestNo) {
                throw unavailable();
            }
        };
    }

    private BusinessException unavailable() {
        return new BusinessException(503, "钱包服务暂时不可用，请稍后重试", OutcomeStatus.UNKNOWN);
    }
}
