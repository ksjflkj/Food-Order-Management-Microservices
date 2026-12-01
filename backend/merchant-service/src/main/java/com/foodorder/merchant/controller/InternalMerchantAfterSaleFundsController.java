package com.foodorder.merchant.controller;

import com.foodorder.common.result.Result;
import com.foodorder.merchant.dto.SettlementAdjustmentDTO;
import com.foodorder.merchant.dto.SettlementBaselineDTO;
import com.foodorder.merchant.dto.SettlementHoldDTO;
import com.foodorder.merchant.service.impl.MerchantAfterSaleFundsService;
import com.foodorder.merchant.vo.SettlementAdjustmentVO;
import com.foodorder.merchant.vo.SettlementHoldVO;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/internal/merchant/settlement/v2")
public class InternalMerchantAfterSaleFundsController {
    private final MerchantAfterSaleFundsService funds;

    public InternalMerchantAfterSaleFundsController(MerchantAfterSaleFundsService funds) {
        this.funds = funds;
    }

    @PostMapping("/baseline")
    public Result<String> baseline(@Valid @RequestBody SettlementBaselineDTO command) {
        funds.baseline(command);
        return Result.successMessage("收入基准已处理");
    }

    @PostMapping("/freeze")
    public Result<SettlementHoldVO> freeze(@Valid @RequestBody SettlementHoldDTO command) {
        return Result.success(funds.freeze(command));
    }

    @PostMapping("/release")
    public Result<SettlementHoldVO> release(@Valid @RequestBody SettlementHoldDTO command) {
        return Result.success(funds.release(command));
    }

    @PostMapping("/adjust")
    public Result<SettlementAdjustmentVO> adjust(
            @Valid @RequestBody SettlementAdjustmentDTO command) {
        return Result.success(funds.adjust(command));
    }
}
