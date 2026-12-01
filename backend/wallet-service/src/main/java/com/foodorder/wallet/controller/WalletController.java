package com.foodorder.wallet.controller;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.foodorder.common.constant.SecurityConstants;
import com.foodorder.common.result.Result;
import com.foodorder.common.result.OutcomeStatus;
import com.foodorder.wallet.dto.WalletRechargeDTO;
import com.foodorder.wallet.dto.WalletTransactionQueryDTO;
import com.foodorder.wallet.service.WalletService;
import com.foodorder.wallet.vo.WalletAccountVO;
import com.foodorder.wallet.vo.WalletTransactionVO;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import static com.foodorder.common.security.RequestIdentity.requireUserId;

@RestController
@RequestMapping("/api/wallet")
public class WalletController {
    private final WalletService walletService;

    public WalletController(WalletService walletService) {
        this.walletService = walletService;
    }

    @GetMapping("/account")
    public Result<WalletAccountVO> account(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId
    ) {
        return Result.success(walletService.getAccount(requireUserId(userId)));
    }

    @GetMapping("/transactions")
    public Result<Page<WalletTransactionVO>> transactions(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            WalletTransactionQueryDTO dto
    ) {
        return Result.success(walletService.pageTransactions(requireUserId(userId), dto));
    }

    @PostMapping("/recharge")
    public Result<WalletTransactionVO> recharge(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @Valid @RequestBody WalletRechargeDTO dto
    ) {
        return Result.success(walletService.recharge(requireUserId(userId), dto))
                .withOutcome(OutcomeStatus.SUCCESS);
    }

}
