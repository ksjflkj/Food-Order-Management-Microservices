package com.foodorder.merchant.controller;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.foodorder.common.constant.SecurityConstants;
import com.foodorder.common.result.Result;
import com.foodorder.merchant.dto.MerchantSettlementQueryDTO;
import com.foodorder.merchant.dto.MerchantWithdrawApplyDTO;
import com.foodorder.merchant.dto.MerchantWithdrawQueryDTO;
import com.foodorder.merchant.entity.MerchantWithdraw;
import com.foodorder.merchant.service.MerchantSettlementService;
import com.foodorder.merchant.vo.MerchantAccountVO;
import com.foodorder.merchant.vo.MerchantSettlementRecordVO;
import com.foodorder.merchant.vo.MerchantWithdrawVO;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import static com.foodorder.common.security.RequestIdentity.requireUserId;

@RestController
@RequestMapping("/api/merchant/settlement")
public class MerchantSettlementController {
    private final MerchantSettlementService merchantSettlementService;

    public MerchantSettlementController(MerchantSettlementService merchantSettlementService) {
        this.merchantSettlementService = merchantSettlementService;
    }

    @GetMapping("/account")
    public Result<MerchantAccountVO> account(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @RequestParam Long merchantId
    ) {
        return Result.success(merchantSettlementService.getAccount(requireUserId(userId), merchantId));
    }

    @GetMapping("/records")
    public Result<Page<MerchantSettlementRecordVO>> records(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            MerchantSettlementQueryDTO query
    ) {
        return Result.success(merchantSettlementService.pageRecords(requireUserId(userId), query));
    }

    @GetMapping("/withdraws")
    public Result<Page<MerchantWithdrawVO>> withdraws(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            MerchantWithdrawQueryDTO query
    ) {
        return Result.success(merchantSettlementService.pageWithdraws(requireUserId(userId), query));
    }

    @PostMapping("/withdraw")
    public Result<MerchantWithdraw> withdraw(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @RequestHeader(value = "Idempotency-Key", required = false) String requestNo,
            @Valid @RequestBody MerchantWithdrawApplyDTO dto
    ) {
        return Result.success(merchantSettlementService.applyWithdraw(requireUserId(userId), requestNo, dto));
    }

}
