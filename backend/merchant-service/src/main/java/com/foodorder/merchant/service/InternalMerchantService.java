package com.foodorder.merchant.service;

import com.foodorder.merchant.entity.Merchant;
import com.foodorder.merchant.vo.AssistantMerchantVO;
import com.foodorder.merchant.vo.MerchantSummaryVO;

import java.math.BigDecimal;
import java.util.List;

public interface InternalMerchantService {
    int MAX_SUMMARY_BATCH_SIZE = 100;

    List<Long> listActiveMerchantIdsByOwner(Long userId);

    List<Long> listActiveMerchantIdsByOwnerPage(Long userId, Long afterId, Integer limit);

    List<Merchant> listActiveMerchantsByOwner(Long userId);

    List<Merchant> listActiveMerchantsByOwnerPage(Long userId, Long afterId, Integer limit);

    MerchantSummaryVO getMerchantSummary(Long merchantId);

    List<MerchantSummaryVO> listMerchantSummaries(List<Long> merchantIds);

    List<Long> findMerchantIdsByShopName(String shopName);

    List<AssistantMerchantVO> searchForAssistant(String keyword, Integer limit);

    AssistantMerchantVO getForAssistant(Long merchantId);

    boolean isActiveMerchantOwner(Long userId, Long merchantId);

    void updateRating(Long merchantId, BigDecimal rating);
}
