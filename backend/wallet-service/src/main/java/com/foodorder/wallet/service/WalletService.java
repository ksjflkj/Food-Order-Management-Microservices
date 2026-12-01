package com.foodorder.wallet.service;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.foodorder.wallet.dto.WalletPayDTO;
import com.foodorder.wallet.dto.WalletRechargeDTO;
import com.foodorder.wallet.dto.WalletRefundDTO;
import com.foodorder.wallet.dto.WalletTransactionQueryDTO;
import com.foodorder.wallet.vo.WalletAccountVO;
import com.foodorder.wallet.vo.WalletTransactionVO;

public interface WalletService {
    WalletAccountVO getAccount(Long userId);

    Page<WalletTransactionVO> pageTransactions(Long userId, WalletTransactionQueryDTO dto);

    WalletTransactionVO recharge(Long userId, WalletRechargeDTO dto);

    WalletTransactionVO pay(WalletPayDTO dto);

    WalletTransactionVO refund(WalletRefundDTO dto);

    /**
     * 按幂等请求号查询流水，不存在时返回 null。
     * 供上游（支付服务超时关单）对账使用：判断「远程扣款到底有没有落地」，
     * 避免调用方在响应丢失/进程崩溃后把已扣款的单直接关掉，造成钱扣了单被关且无对账路径。
     */
    WalletTransactionVO findTransactionByRequestNo(String requestNo);
}
