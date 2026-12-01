package com.foodorder.marketing.mapper.projection;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class MerchantPromotionCount {
    private Long merchantId;
    private Long promotionCount;

    public MerchantPromotionCount() {
    }

    public MerchantPromotionCount(Long merchantId, Long promotionCount) {
        this.merchantId = merchantId;
        this.promotionCount = promotionCount;
    }
}
