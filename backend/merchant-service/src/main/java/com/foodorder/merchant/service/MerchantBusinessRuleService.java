package com.foodorder.merchant.service;

import com.foodorder.merchant.dto.BusinessRuleSaveDTO;
import com.foodorder.merchant.vo.BusinessEligibilityVO;
import com.foodorder.merchant.vo.BusinessRuleVO;
import java.math.BigDecimal;

public interface MerchantBusinessRuleService {
    BusinessRuleVO getOwn(Long userId, Long merchantId);
    BusinessRuleVO save(Long userId, Long merchantId, BusinessRuleSaveDTO dto);
    BusinessEligibilityVO eligibility(Long merchantId, String mode, String areaCode, BigDecimal goodsAmount);
}
