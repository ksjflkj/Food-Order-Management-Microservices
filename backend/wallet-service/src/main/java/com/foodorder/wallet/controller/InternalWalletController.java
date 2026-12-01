package com.foodorder.wallet.controller;

import com.foodorder.common.result.Result;
import com.foodorder.common.result.OutcomeStatus;
import com.foodorder.wallet.dto.WalletPayDTO;
import com.foodorder.wallet.dto.WalletRefundDTO;
import com.foodorder.wallet.service.WalletService;
import com.foodorder.wallet.vo.WalletTransactionVO;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/internal/wallet")
public class InternalWalletController {
    private final WalletService walletService;

    public InternalWalletController(WalletService walletService) {
        this.walletService = walletService;
    }

    @PostMapping("/pay")
    public Result<WalletTransactionVO> pay(@Valid @RequestBody WalletPayDTO dto) {
        return Result.success(walletService.pay(dto)).withOutcome(OutcomeStatus.SUCCESS);
    }

    @PostMapping("/refund")
    public Result<WalletTransactionVO> refund(@Valid @RequestBody WalletRefundDTO dto) {
        return Result.success(walletService.refund(dto)).withOutcome(OutcomeStatus.SUCCESS);
    }

    /**
     * 按幂等请求号查询钱包流水，供支付服务做「钱是否真的扣了」的对账。
     * 支付超时关单前必须先问一次：进程若在扣款成功、支付单 CAS 之前崩溃，
     * 只看支付单状态会误判为「未支付」而关单，造成钱扣了单被关且无对账路径。
     * 流水不存在时返回 data=null（不是错误），调用方据此判定未扣款。
     */
    @GetMapping("/transaction")
    public Result<WalletTransactionVO> findTransaction(@RequestParam("requestNo") String requestNo) {
        return Result.success(walletService.findTransactionByRequestNo(requestNo));
    }
}
