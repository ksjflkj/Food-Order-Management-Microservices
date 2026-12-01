package com.foodorder.product.service;

import com.foodorder.product.vo.MerchantCatalogHealthVO;

public interface MerchantCatalogHealthService {
    MerchantCatalogHealthVO getHealth(Long actorId, Long merchantId, String issue, Integer limit);
}
