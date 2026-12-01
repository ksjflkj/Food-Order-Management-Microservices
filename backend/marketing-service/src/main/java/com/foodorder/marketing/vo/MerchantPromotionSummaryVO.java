package com.foodorder.marketing.vo;

import java.util.ArrayList;
import java.util.List;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class MerchantPromotionSummaryVO {
    private Long merchantId;
    private List<String> tags = new ArrayList<>();
    private Integer couponCount = 0;
    private Integer activityCount = 0;

    public MerchantPromotionSummaryVO() {
    }

    public MerchantPromotionSummaryVO(Long merchantId, List<String> tags, Integer couponCount, Integer activityCount) {
        this.merchantId = merchantId;
        this.tags = tags == null ? new ArrayList<>() : tags;
        this.couponCount = couponCount == null ? 0 : couponCount;
        this.activityCount = activityCount == null ? 0 : activityCount;
    }

}
