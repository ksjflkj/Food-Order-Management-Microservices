package com.foodorder.merchant.service;

import com.foodorder.merchant.vo.MerchantAssistantSettlementSummaryVO;
import com.foodorder.merchant.vo.MerchantAssistantStoreVO;

import java.util.List;

public interface MerchantAssistantQueryService {
    List<MerchantAssistantStoreVO> listOwnedStores(Long actorId);

    List<MerchantAssistantStoreVO> listOwnedStoresPage(Long actorId, Long afterId, Integer limit);

    MerchantAssistantSettlementSummaryVO getSettlementSummary(
            Long actorId,
            Long merchantId,
            Integer days,
            Integer recentLimit
    );
}
