package com.foodorder.merchant.service;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.foodorder.merchant.dto.MerchantSettlementQueryDTO;
import com.foodorder.merchant.dto.MerchantWithdrawApplyDTO;
import com.foodorder.merchant.dto.MerchantWithdrawQueryDTO;
import com.foodorder.merchant.dto.MerchantWithdrawReviewDTO;
import com.foodorder.merchant.vo.MerchantWithdrawReviewResult;
import com.foodorder.merchant.dto.SettlementOrderDTO;
import com.foodorder.merchant.entity.MerchantWithdraw;
import com.foodorder.merchant.vo.AdminSettlementSummaryVO;
import com.foodorder.merchant.vo.MerchantAccountVO;
import com.foodorder.merchant.vo.MerchantSettlementRecordVO;
import com.foodorder.merchant.vo.MerchantWithdrawVO;

public interface MerchantSettlementService {
    MerchantAccountVO getAccount(Long userId, Long merchantId);

    Page<MerchantSettlementRecordVO> pageRecords(Long userId, MerchantSettlementQueryDTO query);

    MerchantWithdraw applyWithdraw(Long userId, String requestNo, MerchantWithdrawApplyDTO dto);

    Page<MerchantWithdrawVO> pageWithdraws(Long userId, MerchantWithdrawQueryDTO query);

    Page<MerchantWithdrawVO> pageAdminWithdraws(MerchantWithdrawQueryDTO query);

    AdminSettlementSummaryVO getAdminSummary();

    void approveWithdraw(Long id);

    void rejectWithdraw(Long id, String rejectReason);

    MerchantWithdrawReviewResult reviewWithdraw(Long adminId, MerchantWithdrawReviewDTO dto, boolean approve);

    void settleOrder(SettlementOrderDTO dto);

    void reverseOrder(SettlementOrderDTO dto);
}
