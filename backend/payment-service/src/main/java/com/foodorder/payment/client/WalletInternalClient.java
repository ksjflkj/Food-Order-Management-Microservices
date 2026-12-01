package com.foodorder.payment.client;

import com.foodorder.common.result.Result;
import com.foodorder.payment.client.dto.WalletPayRequestDTO;
import com.foodorder.payment.client.dto.WalletRefundRequestDTO;
import com.foodorder.payment.client.dto.WalletTransactionDTO;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;

@FeignClient(name = "wallet-service", fallbackFactory = WalletInternalClientFallbackFactory.class)
public interface WalletInternalClient {
    @GetMapping("/internal/wallet/refund-origin")
    Result<com.foodorder.payment.client.dto.WalletRefundOriginFactDTO> refundOrigin(@RequestParam("requestNo") String requestNo);
    @PostMapping("/internal/wallet/pay")
    Result<WalletTransactionDTO> pay(@RequestBody WalletPayRequestDTO dto);

    @PostMapping("/internal/wallet/refund")
    Result<WalletTransactionDTO> refund(@RequestBody WalletRefundRequestDTO dto);

    /**
     * 按幂等请求号回查钱包流水，用于「钱是否真的扣了」的对账。
     * 超时关单前必须调用：只看本地支付单状态无法区分「从未扣款」与
     * 「已扣款但 CAS 前进程崩溃」，后者直接关单会造成钱扣了单被关。
     */
    @GetMapping("/internal/wallet/transaction")
    Result<WalletTransactionDTO> findTransaction(@RequestParam("requestNo") String requestNo);
}
