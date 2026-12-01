package com.foodorder.wallet.controller;

import com.foodorder.common.exception.BusinessException;
import com.foodorder.common.result.Result;
import com.foodorder.wallet.service.impl.WalletRefundFactQueryService;
import com.foodorder.wallet.vo.WalletRefundOriginFactVO;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/internal/wallet")
public class InternalWalletRefundFactController {
    private final WalletRefundFactQueryService service;

    public InternalWalletRefundFactController(WalletRefundFactQueryService service) {
        this.service = service;
    }

    @GetMapping("/refund-origin")
    public Result<WalletRefundOriginFactVO> origin(
            @RequestHeader(value = "X-Internal-Caller", required = false) String caller,
            @RequestParam String requestNo) {
        if (!"payment-service".equals(caller)) throw new BusinessException(403, "仅支付服务可核对原扣款关联");
        return Result.success(service.origin(requestNo));
    }
}
