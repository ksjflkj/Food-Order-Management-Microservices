package com.foodorder.merchant.controller;

import com.foodorder.common.result.Result;
import com.foodorder.merchant.dto.SettlementOrderDTO;
import com.foodorder.merchant.service.MerchantSettlementService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/internal/merchant/settlement")
public class InternalMerchantSettlementController {
    private final MerchantSettlementService merchantSettlementService;

    public InternalMerchantSettlementController(MerchantSettlementService merchantSettlementService) {
        this.merchantSettlementService = merchantSettlementService;
    }

    @PostMapping("/order")
    public Result<String> settleOrder(@Valid @RequestBody SettlementOrderDTO dto) {
        merchantSettlementService.settleOrder(dto);
        return Result.successMessage("订单结算成功");
    }

    @PostMapping("/order/refund")
    public Result<String> reverseOrder(@Valid @RequestBody SettlementOrderDTO dto) {
        merchantSettlementService.reverseOrder(dto);
        return Result.successMessage("订单结算冲回成功");
    }
}
