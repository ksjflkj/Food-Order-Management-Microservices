package com.foodorder.merchant.service;

import com.foodorder.merchant.dto.MerchantSaveDTO;
import com.foodorder.merchant.vo.MerchantManageVO;

import java.util.List;

public interface MerchantManageService {
    List<MerchantManageVO> listApprovedMerchants(Long userId);

    List<MerchantManageVO> listAllMerchants(Long userId);

    void apply(Long userId, MerchantSaveDTO dto);

    void updateOwnMerchant(Long userId, MerchantSaveDTO dto);

    void toggleOpen(Long userId, Long merchantId, boolean open);
}
