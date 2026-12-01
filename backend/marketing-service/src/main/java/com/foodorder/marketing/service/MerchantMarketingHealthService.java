package com.foodorder.marketing.service;

import com.foodorder.marketing.vo.MerchantMarketingHealthVO;

public interface MerchantMarketingHealthService {
    MerchantMarketingHealthVO getHealth(Long actorId, Long merchantId, String issue, Integer limit);
}
